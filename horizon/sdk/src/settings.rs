use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::Mutex;
use std::sync::atomic::{AtomicBool, Ordering};

use crate::logic::contract::{Config as Values, Rule};
use crate::logic::settings::{self as logic, CreateScreen, RuleCommand, Rules};
use mod_api::{
    ClientHost, Command, CommandArgumentValue, Config, ConfigFile, ConfigKind, ConfigPath, Flow,
    Host, HostSide, PlayerCommandEvent, RegisterCommandsEvent, RegisterConfigsEvent, Registrar,
    RunModCommandEvent, ScreenKeyPressedPreEvent, ScreenMouseButtonPressedPreEvent,
    ScreenRenderPostEvent, ServerHost, SettingChangedEvent, SettingSpec, SoundPlay, Text,
};

static WORLD_RULES: Mutex<Option<(PathBuf, Rules)>> = Mutex::new(None);
static SERVER_CONFIG: Mutex<Values> = Mutex::new(Values::DEFAULT);
// The config values that the page of Options > Mods must show next. A config hook cannot write a
// setting (the Config phase refuses `set_setting`), so a later client hook writes them.
static PAGE_SYNC: Mutex<Option<Values>> = Mutex::new(None);
// True after the first client hook read the config file for the page.
static PAGE_READ: AtomicBool = AtomicBool::new(false);
// The Create New World screen that is open, or the last one. None after the title, the world list
// or Edit World was shown: the next Create New World screen is a new one.
static CREATE: Mutex<Option<CreateScreen>> = Mutex::new(None);

pub(super) fn config() -> Values {
    *SERVER_CONFIG
        .lock()
        .unwrap_or_else(|error| error.into_inner())
}

fn set_config(values: Values) {
    *SERVER_CONFIG
        .lock()
        .unwrap_or_else(|error| error.into_inner()) = values;
}

pub(super) fn rule(host: &dyn ServerHost, rule: Rule) -> bool {
    let path = host.world_dir().map(|world| rules_path(&world));
    WORLD_RULES
        .lock()
        .unwrap_or_else(|error| error.into_inner())
        .as_ref()
        .filter(|(current, _)| Some(current.as_path()) == path.as_deref())
        .map_or(Rules::DEFAULT, |(_, rules)| *rules)
        .get(rule)
}

fn rules_path(world: &Path) -> PathBuf {
    world.join(logic::WORLD_FOLDER).join(logic::RULES_FILE)
}

fn save_rules(path: &Path, rules: Rules) -> io::Result<()> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent)?;
    }
    let temporary = path.with_extension("tmp");
    fs::write(&temporary, logic::rules_text(rules))?;
    fs::rename(temporary, path)
}

/// True when the open world is hardcore, read from its `level.dat`. The SDK has no call for it.
/// A missing or unreadable file counts as not hardcore. Hardcore never changes in a world, but the
/// read is cheap and a death is rare, so nothing is cached.
pub(super) fn is_hardcore(host: &dyn ServerHost) -> bool {
    host.world_dir()
        .and_then(|world| fs::read(world.join("level.dat")).ok())
        .is_some_and(|bytes| crate::logic::dat::level_is_hardcore(&bytes))
}

/// The rules of a Java world, read from its game rules saved data (26.1 ids and older names).
fn import_java_rules(world: &Path) -> Option<Rules> {
    let file = world.join("data").join("minecraft").join("game_rules.dat");
    crate::logic::dat::import_game_rules(&fs::read(file).ok()?)
}

pub(super) fn load_world(host: &dyn ServerHost) {
    let Some(world) = host.world_dir() else {
        return;
    };
    let path = rules_path(&world);
    let rules = match fs::read_to_string(&path) {
        // The mod's own file wins once it exists.
        Ok(text) => logic::parse_rules(&text),
        Err(error) if error.kind() == io::ErrorKind::NotFound => {
            let rules = first_rules(host, &world);
            if let Err(error) = save_rules(&path, rules) {
                eprintln!("[BMH] Could not create the world rules: {error}");
            }
            rules
        }
        Err(error) => {
            eprintln!("[BMH] Could not read the world rules: {error}");
            Rules::DEFAULT
        }
    };
    *WORLD_RULES
        .lock()
        .unwrap_or_else(|error| error.into_inner()) = Some((path, rules));
}

/// The rules of a world that has no rules file yet. A new world (game time 0) takes the choice of
/// the Create New World screen it was made from, if the window left one. A Java world imports its
/// saved rule values. Any other world starts with every rule on. A dedicated server has no choice
/// file, so its new worlds start with every rule on.
fn first_rules(host: &dyn ServerHost, world: &Path) -> Rules {
    let new_world = host
        .level("minecraft:overworld")
        .and_then(|level| level.game_time(host))
        == Some(0);
    let choice = if new_world { take_choice(host) } else { None };
    let rules = logic::initial_rules(None, import_java_rules(world), new_world, choice);
    eprintln!(
        "[BMH] World rules created: new world = {new_world}, Balanced Hardcore = {}",
        logic::bool_text(rules.any())
    );
    rules
}

/// The choice of the last Create New World screen, from the mod's data folder. The file is
/// emptied when it is read, so that only one world takes it.
fn take_choice(host: &dyn Host) -> Option<Rules> {
    let path = ConfigPath::new(logic::CHOICE_FILE).ok()?;
    let files = host.data_files();
    let bytes = files.read(&path).ok()?;
    let choice = logic::parse_choice(&String::from_utf8_lossy(&bytes));
    if choice.is_some()
        && let Err(error) = files.write(&path, b"")
    {
        eprintln!("[BMH] Could not empty the Balanced Hardcore choice: {error:?}");
    }
    choice
}

fn command_result(host: &dyn ServerHost, command: RuleCommand) -> Vec<Text> {
    let path = host.world_dir().map(|world| rules_path(&world));
    let mut world = WORLD_RULES
        .lock()
        .unwrap_or_else(|error| error.into_inner());
    let current = world
        .as_mut()
        .filter(|(current, _)| Some(current.as_path()) == path.as_deref());
    let rules = current.as_ref().map_or(Rules::DEFAULT, |(_, rules)| *rules);
    let rule_text = |key, rule, value| {
        Text::translate(
            key,
            vec![
                Text::literal(logic::rule_id(rule)),
                Text::literal(logic::bool_text(value)),
            ],
        )
    };
    match command {
        RuleCommand::List => Rule::ALL
            .iter()
            .map(|&rule| rule_text(logic::KEY_QUERY, rule, rules.get(rule)))
            .collect(),
        RuleCommand::Query(rule) => vec![rule_text(logic::KEY_QUERY, rule, rules.get(rule))],
        RuleCommand::Set(rule, value) => {
            let Some((path, rules)) = current else {
                return vec![Text::literal("The BMH world rules are unavailable.")];
            };
            let updated = rules.with(rule, value);
            if let Err(error) = save_rules(path, updated) {
                eprintln!("[BMH] Could not save the world rules: {error}");
                return vec![Text::literal("The BMH world rules could not be saved.")];
            }
            *rules = updated;
            vec![rule_text(logic::KEY_SET, rule, value)]
        }
        RuleCommand::UnknownRule(name) => vec![Text::translate(
            logic::KEY_UNKNOWN,
            vec![Text::literal(name)],
        )],
        RuleCommand::BadValue(value) => vec![Text::translate(
            logic::KEY_BAD_VALUE,
            vec![Text::literal(value)],
        )],
        RuleCommand::Usage => vec![Text::translate(logic::KEY_USAGE, vec![])],
        RuleCommand::NotMine => Vec::new(),
    }
}

pub(super) fn register_commands(event: &mut RegisterCommandsEvent<'_>) {
    event.commands.push(Command::op(
        "bmh rule [name:word] [value:boolean]",
        logic::COMMAND_LEVEL,
    ));
}

pub(super) fn run_command(host: &mut dyn ServerHost, event: &RunModCommandEvent<'_>) -> Flow {
    if !event
        .command
        .literals
        .iter()
        .map(String::as_str)
        .eq(["bmh", "rule"])
    {
        return Flow::Continue;
    }
    let mut line = String::from("bmh rule");
    if let Some(CommandArgumentValue::String(name)) = event.command.argument("name") {
        line.push(' ');
        line.push_str(name);
    }
    if let Some(CommandArgumentValue::Boolean(value)) = event.command.argument("value") {
        line.push(' ');
        line.push_str(logic::bool_text(*value));
    }
    for reply in command_result(host, logic::parse_rule_command(&line)) {
        let _ = host.commands().feedback(reply);
    }
    Flow::Cancel
}

pub(super) fn player_command(host: &dyn ServerHost, event: &mut PlayerCommandEvent<'_>) -> Flow {
    let alias = logic::gamerule_line_to_bmh(event.command);
    let command = logic::parse_rule_command(alias.as_deref().unwrap_or(event.command));
    if matches!(command, RuleCommand::NotMine) {
        return Flow::Continue;
    }
    let allowed = host
        .player(event.player)
        .and_then(|player| player.permission_level(host))
        .is_some_and(logic::may_run_rule);
    if allowed {
        event.replies.extend(command_result(host, command));
    } else {
        let mut denial = Text::translate("command.unknown.command", vec![]);
        denial.style.color = Some(String::from("red"));
        event.replies.push(denial);
    }
    Flow::Cancel
}

pub(super) fn register_configs(event: &mut RegisterConfigsEvent<'_>) {
    event.configs.push(Config::new(
        crate::ID,
        ConfigKind::Common,
        &logic::config_text(Values::DEFAULT),
    ));
}

/// A `Common` config loads once per process: on the window of a client, which its single player
/// server shares, or on a dedicated server (`ConfigKind::Common`). So both sides keep the values.
pub(super) fn apply_config(host: HostSide, config: &ConfigFile) {
    if config.mod_id != crate::ID || config.kind != ConfigKind::Common {
        return;
    }
    let (values, corrected) = logic::parse_config_checked(&config.text);
    set_config(values);
    *PAGE_SYNC.lock().unwrap_or_else(|error| error.into_inner()) = Some(values);
    if corrected {
        let files = match host {
            HostSide::Server(host) => host.config_files(),
            HostSide::Client(host) => host.config_files(),
        };
        let text = logic::config_text(values);
        if let Err(error) =
            ConfigPath::new(&config.file).and_then(|path| files.write(&path, text.as_bytes()))
        {
            eprintln!("[BMH] Could not correct the common configuration: {error:?}");
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The config page of Options > Mods (Java: client/config/ConfigScreen)
// ---------------------------------------------------------------------------------------------

/// Registers the three sliders of the page. The SDK draws the page and enables its Config button
/// when a mod has settings (`Registrar::register_setting`).
pub(super) fn register(registrar: &mut dyn Registrar) {
    for setting in logic::PAGE {
        let default = logic::field_value(Values::DEFAULT, setting.field);
        let spec = SettingSpec::range(
            setting.key,
            setting.label,
            f64::from(setting.min),
            f64::from(setting.max),
            f64::from(setting.step),
            f64::from(default),
        )
        .tooltip(setting.tooltip);
        if let Err(error) = registrar.register_setting(spec) {
            eprintln!("[BMH] Could not register the setting {}: {error}", setting.key);
        }
    }
}

/// The values of `config/bmh-common.toml` as the file holds them now.
fn read_config_file(host: &dyn Host) -> Option<Values> {
    let path = ConfigPath::new(logic::CONFIG_FILE).ok()?;
    let bytes = host.config_files().read(&path).ok()?;
    Some(logic::parse_config(&String::from_utf8_lossy(&bytes)))
}

/// Writes the config values into the three settings of the page, when a config hook or the first
/// client hook asks for it. A setting that already holds the value is not written.
pub(super) fn sync_page(host: &dyn ClientHost) {
    let pending = {
        let mut sync = PAGE_SYNC.lock().unwrap_or_else(|error| error.into_inner());
        if !PAGE_READ.swap(true, Ordering::Relaxed) && sync.is_none() {
            *sync = read_config_file(host);
        }
        sync.take()
    };
    let Some(values) = pending else { return };
    for setting in logic::PAGE {
        let text = logic::page_text(logic::field_value(values, setting.field));
        if host.setting(crate::ID, setting.key).as_deref() != Some(text.as_str()) {
            host.set_setting(crate::ID, setting.key, &text);
        }
    }
}

/// The player moved a slider of the page. The module writes the new value into the config file,
/// as the Done button of the Java screen does, and the single player server uses it at once.
pub(super) fn setting_changed(host: &mut dyn ClientHost, event: &SettingChangedEvent<'_>) {
    if event.mod_id != crate::ID {
        return;
    }
    let Some(setting) = logic::page_setting(event.key) else {
        return;
    };
    let Some(value) = host.setting_f64(setting.key) else {
        return;
    };
    let base = read_config_file(host).unwrap_or_else(config);
    let (values, moved) = logic::config_from_page(base, setting.field, value);
    let shown = logic::field_value(values, setting.field);
    if f64::from(shown) != value {
        host.set_setting(crate::ID, setting.key, &logic::page_text(shown));
    }
    if let Some(field) = moved {
        let other = logic::page_setting_of(field);
        let text = logic::page_text(logic::field_value(values, field));
        host.set_setting(crate::ID, other.key, &text);
    }
    set_config(values);
    let text = logic::config_text(values);
    if let Err(error) = ConfigPath::new(logic::CONFIG_FILE)
        .and_then(|path| host.config_files().write(&path, text.as_bytes()))
    {
        eprintln!("[BMH] Could not save the common configuration: {error:?}");
    }
}

// ---------------------------------------------------------------------------------------------
// The Create New World button (Java: mixin/CreateWorldGameTabMixin)
// ---------------------------------------------------------------------------------------------

/// The modifier bit of Ctrl for the tab keys: Cmd on macOS, as Horizon's own tab bar reads it.
/// GLFW bits: Shift 1, Control 2, Alt 4, Super 8.
fn ctrl_down(modifiers: u32) -> bool {
    let bit = if cfg!(target_os = "macos") { 8 } else { 2 };
    modifiers & bit != 0
}

const SHIFT: u32 = 1;

/// Keeps the choice where the single player server reads it when it opens the new world.
fn write_choice(host: &dyn ClientHost, screen: CreateScreen) {
    let written = ConfigPath::new(logic::CHOICE_FILE)
        .and_then(|path| host.data_files().write(&path, screen.choice().as_bytes()));
    if let Err(error) = written {
        eprintln!("[BMH] Could not save the Balanced Hardcore choice: {error:?}");
    }
}

/// Runs `act` on the open Create New World screen. The first call for a screen starts it on the
/// Game tab with the button ON, and writes that choice.
fn with_create<R>(host: &dyn ClientHost, act: impl FnOnce(&mut CreateScreen) -> R) -> R {
    let mut open = CREATE.lock().unwrap_or_else(|error| error.into_inner());
    let started = open.is_none();
    let screen = open.get_or_insert(CreateScreen::NEW);
    let result = act(screen);
    let screen = *screen;
    drop(open);
    if started {
        write_choice(host, screen);
    }
    result
}

/// Draws the button on the Game tab, under Allow Commands, with the Java tooltip.
pub(super) fn create_render(host: &dyn ClientHost, event: &mut ScreenRenderPostEvent<'_>) {
    let id = event.screen.id;
    if logic::is_create_entry(id) {
        *CREATE.lock().unwrap_or_else(|error| error.into_inner()) = None;
        return;
    }
    if id != logic::CREATE_SCREEN {
        return;
    }
    let window = event.screen.rect;
    let screen = with_create(host, |screen| *screen);
    let Some(rect) = screen.button(window) else {
        return;
    };
    let mouse = event.screen.mouse;
    let hovered = logic::inside(rect, mouse);
    let value = if screen.enabled { "options.on" } else { "options.off" };
    let label = Text::translate(
        "options.generic_value",
        vec![
            Text::translate(logic::KEY_CREATE_BUTTON, vec![]),
            Text::translate(value, vec![]),
        ],
    );
    let draw = &mut *event.draw;
    let _ = draw.widget_button(rect, &label, true, hovered);
    if hovered {
        let info = host.translate(logic::KEY_CREATE_INFO).unwrap_or_default();
        let lines: Vec<Text> =
            logic::wrap_words(&info, logic::TOOLTIP_WIDTH, |text| draw.text_width(text))
                .into_iter()
                .map(Text::literal)
                .collect();
        if !lines.is_empty() {
            let _ = draw.gui_tooltip(&lines, mouse);
        }
    }
}

/// A left press on the button flips the choice and goes no further. Any other press is the game's;
/// the module only follows the tab it opens.
pub(super) fn create_click(
    host: &dyn ClientHost,
    event: &ScreenMouseButtonPressedPreEvent<'_>,
) -> Flow {
    if event.screen.id != logic::CREATE_SCREEN || event.button != 0 {
        return Flow::Continue;
    }
    let (window, mouse) = (event.screen.rect, event.screen.mouse);
    let (flipped, screen) = with_create(host, |screen| (screen.press(window, mouse), *screen));
    if !flipped {
        return Flow::Continue;
    }
    write_choice(host, screen);
    host.play_local_sound(&SoundPlay::ui("minecraft:ui.button.click"), 0);
    Flow::Cancel
}

/// Follows the tab keys of Create New World. The key always goes on to the game.
pub(super) fn create_key(host: &dyn ClientHost, event: &ScreenKeyPressedPreEvent<'_>) {
    if event.screen.id != logic::CREATE_SCREEN {
        return;
    }
    let (ctrl, shift) = (ctrl_down(event.modifiers), event.modifiers & SHIFT != 0);
    with_create(host, |screen| screen.key(event.key, ctrl, shift));
}
