use std::collections::{HashMap, HashSet};
use std::sync::{Mutex, OnceLock};

use crate::logic::{ids, respawn, totem};
use mod_api::{
    ActiveEffect, ClientHost, Flow, Hand, Identifier, ItemActivationEvent, ItemPart, ItemStack,
    LivingDeathEvent, LivingUseTotemEvent, Registrar, ServerHost, StatType, Text, TooltipEvent,
};

use crate::respawn::player_by_entity;

#[derive(Default)]
struct Pending {
    saves: HashSet<u128>,
    hand: HashMap<i32, bool>,
    undying: HashSet<u128>,
}

static PENDING: OnceLock<Mutex<Pending>> = OnceLock::new();

fn pending() -> std::sync::MutexGuard<'static, Pending> {
    PENDING
        .get_or_init(Mutex::default)
        .lock()
        .unwrap_or_else(|error| error.into_inner())
}

/// What the local player carried at the end of the last client tick.
static CARRIED: Mutex<totem::Carried> = Mutex::new(totem::Carried {
    undying_in_hand: false,
    totem_anywhere: false,
    dormant_in_hand: false,
});

fn lock_carried() -> std::sync::MutexGuard<'static, totem::Carried> {
    CARRIED.lock().unwrap_or_else(|error| error.into_inner())
}

fn carried_now(host: &dyn ClientHost) -> totem::Carried {
    let Some(player) = host.local_player() else {
        return totem::Carried::default();
    };
    let hands: Vec<_> = host
        .living(player.entity())
        .map(|living| {
            [Hand::Main, Hand::Off]
                .into_iter()
                .filter_map(|hand| living.hand_item(host, hand))
                .collect()
        })
        .unwrap_or_default();
    // `inventory_slots` answers only on the server. `inventory` also reads the local player on a client.
    let inventory = player.inventory(host).unwrap_or_default();
    let hands: Vec<_> = hands.iter().map(|stack| stack.item().id(host)).collect();
    let inventory: Vec<_> = inventory
        .iter()
        .map(|stack| stack.item().id(host))
        .collect();
    totem::carried(
        hands.iter().map(|id| &**id),
        inventory.iter().map(|id| &**id),
    )
}

pub(super) fn client_tick(host: &dyn ClientHost) {
    let carried = carried_now(host);
    *lock_carried() = carried;
}

/// The game shows the vanilla totem when no hand item protects. Show the Totem of Eternity
/// when it saved the player, or when the moon ritual woke it.
pub(super) fn item_activation(host: &dyn ClientHost, event: &mut ItemActivationEvent<'_>) {
    let before = *lock_carried();
    let shown = event.stack.item().id(host);
    if !totem::shows_eternal_totem(&shown, before, carried_now(host)) {
        return;
    }
    if let Some(key) =
        Identifier::parse_namespaced(ids::TOTEM_OF_ETERNITY).and_then(|id| host.item_key(&id))
    {
        *event.stack = ItemStack::of(key);
    }
}

/// The tooltip of the four totem items: the lines of `totem::tooltip`, under the name.
struct TotemTooltip;

#[mod_api::horizon_part]
impl ItemPart for TotemTooltip {
    fn tooltip(&self, host: &dyn ClientHost, event: &mut TooltipEvent<'_>) {
        let item = event.stack.item().id(host);
        for (offset, line) in totem::tooltip(&item).into_iter().enumerate() {
            let arguments = line
                .number
                .map(|number| Text::literal(number.to_string()))
                .into_iter()
                .collect();
            let mut text = Text::translate(line.key, arguments);
            text.style.color = Some(format!("#{:06x}", line.color));
            let index = (1 + offset).min(event.lines.len());
            event.lines.insert(index, (text, u32::MAX));
        }
    }
}

pub(super) fn register(registrar: &mut dyn Registrar) {
    for id in [
        ids::TOTEM_OF_ETERNITY,
        ids::SLEEPING_TOTEM,
        ids::DORMANT_TOTEM,
        ids::ECHO_HEART,
    ] {
        let item = registrar.item_key(id);
        registrar.item_part(item, TotemTooltip);
    }
}

pub(super) fn reset() {
    *pending() = Pending::default();
}

pub(super) fn on_death(host: &mut dyn ServerHost, event: &LivingDeathEvent<'_>) -> Flow {
    if event.kind != "minecraft:player" || bypasses_protection(host, event.source.damage_type) {
        return Flow::Continue;
    }
    let Some(player) = player_by_entity(host, event.entity) else {
        return Flow::Continue;
    };
    let Some(living) = host.living(player.entity()) else {
        return Flow::Continue;
    };
    let (Some(awake), Some(dormant)) = (
        Identifier::parse_namespaced(ids::TOTEM_OF_ETERNITY),
        Identifier::parse_namespaced(ids::SLEEPING_TOTEM),
    ) else {
        return Flow::Continue;
    };
    let (Some(awake), Some(dormant)) = (host.item_key(&awake), host.item_key(&dormant)) else {
        return Flow::Continue;
    };
    let Some(slot) = player.inventory_slots(host).and_then(|slots| {
        slots
            .into_iter()
            .find_map(|(slot, stack)| (stack.item() == awake).then_some(slot))
    }) else {
        return Flow::Continue;
    };

    // The engine attempts a held protector before it calls the death hook.
    // Restore health before writing a living player's inventory.
    if !living.set_health(host, totem::SAVE_HEALTH) {
        return Flow::Continue;
    }
    if let Err(error) = player.set_inventory_slot(host, slot, Some(ItemStack::of(dormant))) {
        let _ = living.set_health(host, 0.0);
        eprintln!("[BMH] Could not replace the inventory totem: {error:?}");
        return Flow::Continue;
    }

    living.remove_all_effects(host);
    for effect in totem::SAVE_EFFECTS {
        if let Some(id) = host.effect_key(effect.id) {
            living.add_effect(
                host,
                &ActiveEffect::new(
                    id,
                    effect.duration,
                    i32::from(effect.amplifier),
                    false,
                    true,
                    true,
                ),
            );
        }
    }
    player.award_stat(host, StatType::Used, ids::TOTEM_OF_ETERNITY, 1);
    player
        .entity()
        .game_event(host, "minecraft:item_interact_finish");
    player.entity().broadcast_event(host, 35);
    if let Some(name) = player.name(host) {
        eprintln!("[BMH] The Totem of Eternity saved {name} and is now dormant");
    }
    pending().saves.insert(player.uuid());
    Flow::Cancel
}

pub(super) fn inspect_hand(event: &LivingUseTotemEvent<'_>) {
    if event.kind == "minecraft:player" {
        pending()
            .hand
            .insert(event.entity, event.item == "minecraft:totem_of_undying");
    }
}

pub(super) fn used_hand_item(host: &dyn ServerHost, uuid: u128) {
    let Some(player) = host.player(uuid) else {
        return;
    };
    let mut pending = pending();
    if pending.hand.remove(&(player.entity().id() as i32)) == Some(true) {
        pending.undying.insert(uuid);
    }
}

pub(super) fn end_tick(host: &mut dyn ServerHost) {
    let (saves, undying) = {
        let mut pending = pending();
        pending.hand.clear();
        (
            std::mem::take(&mut pending.saves),
            std::mem::take(&mut pending.undying),
        )
    };
    for uuid in saves {
        if let Some(command) = host
            .player(uuid)
            .and_then(|player| player.name(host))
            .and_then(|name| respawn::award_command(&name, totem::SAVED_ADVANCEMENT))
        {
            host.commands().run_command(&command);
        }
    }
    if let Some(fire_resistance) = host.effect_key("minecraft:fire_resistance") {
        for uuid in undying {
            if let Some(living) = host
                .player(uuid)
                .and_then(|player| host.living(player.entity()))
            {
                living.remove_effect(host, fire_resistance);
            }
        }
    }
}

fn bypasses_protection(host: &dyn ServerHost, damage_type: &str) -> bool {
    respawn::BYPASSES_INVULNERABILITY.contains(&damage_type)
        || host
            .registry_entry("minecraft:damage_type", damage_type)
            .and_then(|entry| {
                host.registry_entry_in_tag(&entry, "minecraft:bypasses_invulnerability")
            })
            .unwrap_or(false)
}
