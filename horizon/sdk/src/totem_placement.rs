use crate::logic::ids;
use mod_api::{
    BlockPart, ContentsChangedEvent, Flow, Host, Identifier, InventoryMoveItemEvent, ItemResource,
    ItemStack, LevelRef, MenuContainer, MenuPart, MenuSlotRulesEvent, Registrar, ServerHost, Tag,
};

const STORAGE_MENUS: &[&str] = &[
    "minecraft:generic_9x1",
    "minecraft:generic_9x2",
    "minecraft:generic_9x3",
    "minecraft:generic_9x4",
    "minecraft:generic_9x5",
    "minecraft:generic_9x6",
    "minecraft:generic_3x3",
    "minecraft:shulker_box",
    "minecraft:hopper",
    "minecraft:furnace",
    "minecraft:blast_furnace",
    "minecraft:smoker",
    "minecraft:brewing_stand",
    "minecraft:anvil",
    "minecraft:smithing",
    "minecraft:grindstone",
    "minecraft:enchantment",
    "minecraft:merchant",
    "minecraft:beacon",
    "horizon:mount_inventory",
];

/// The levels a hopper can tick in. The hopper hook gives no level, so the mod looks for the
/// one in place.
const LEVELS: &[&str] = &[
    "minecraft:overworld",
    "minecraft:the_nether",
    "minecraft:the_end",
];

struct TotemLimit;

#[mod_api::horizon_part]
impl MenuPart for TotemLimit {
    fn menu_slot_rules(&self, host: &dyn Host, event: &mut MenuSlotRulesEvent<'_>) {
        if !event.may_place || event.container == MenuContainer::Player {
            return;
        }
        let Some(awake) =
            Identifier::parse_namespaced(ids::TOTEM_OF_ETERNITY).and_then(|id| host.item_key(&id))
        else {
            return;
        };
        if event.stack.item() != awake {
            return;
        }
        if let Some(slots) = event.context.slots.get(event.container as usize) {
            event.may_place = !slots.iter().enumerate().any(|(index, stack)| {
                index != event.slot && stack.as_ref().is_some_and(|stack| stack.item() == awake)
            });
        }
    }
}

/// A dropper puts its item into the container it faces with no hook to refuse it
/// (Horizon's `dispense_from`). Its own change notice comes after the move, so the mod
/// gives a second totem back to the dropper there.
struct DropperLimit;

#[mod_api::horizon_part]
impl BlockPart for DropperLimit {
    fn contents_changed(&self, host: &mut dyn ServerHost, event: &mut ContentsChangedEvent) {
        dropper_changed(host, event);
    }
}

pub(super) fn register(registrar: &mut dyn Registrar) {
    for menu in STORAGE_MENUS {
        registrar.menu_part(menu, TotemLimit);
    }
    let dropper = registrar.block_key("minecraft:dropper");
    registrar.block_part(dropper, DropperLimit);
}

/// A hopper moves one item (Java: `I_ContainerTotemMixin.canPlaceItem`). The move is refused
/// when the destination already holds a Totem of Eternity. A minecart or a boat has no block
/// entity at its position, so it is not checked.
pub(super) fn hopper_move(host: &dyn Host, event: &InventoryMoveItemEvent<'_>) -> Flow {
    if event.item != ids::TOTEM_OF_ETERNITY || event.source == event.destination {
        return Flow::Continue;
    }
    let Some(level) = LEVELS
        .iter()
        .filter_map(|dimension| host.level(dimension))
        .find(|level| level.in_place(host))
    else {
        return Flow::Continue;
    };
    if totems_at(host, level, event.destination) > 0 {
        Flow::Cancel
    } else {
        Flow::Continue
    }
}

fn dropper_changed(host: &mut dyn ServerHost, event: &ContentsChangedEvent) {
    let level = event.level;
    let pos = [event.pos.x, event.pos.y, event.pos.z];
    let Some(target) = level
        .block_property(host, pos, "facing")
        .and_then(|facing| offset(pos, &facing))
    else {
        return;
    };
    if totems_at(host, level, target) < 2 {
        return;
    }
    let Some(awake) =
        Identifier::parse_namespaced(ids::TOTEM_OF_ETERNITY).and_then(|id| host.item_key(&id))
    else {
        return;
    };
    let resource = ItemResource::of(&ItemStack::of(awake));
    let (Some(into), Some(back)) = (
        level.capability(host, &mod_api::ITEMS, target, None),
        level.capability(host, &mod_api::ITEMS, pos, None),
    ) else {
        return;
    };
    // The last totem in the target is the one the dropper added: its slots fill from the first.
    let moved = mod_api::run_transaction(host, |host, tx| {
        let Some(slot) = (0..into.size(host)).rev().find(|&slot| {
            into.resource(host, slot)
                .is_some_and(|held| held == resource)
        }) else {
            return Err(());
        };
        if into.extract(host, tx, slot, &resource, 1) != 1 {
            return Err(());
        }
        if back.insert_any(host, tx, &resource, 1) != 1 {
            return Err(());
        }
        Ok(())
    });
    if moved.is_err() {
        eprintln!("[BMH] A dropper at {pos:?} put a second Totem of Eternity in {target:?}");
    }
}

/// The block next to `pos` on the side `facing` names.
fn offset([x, y, z]: [i32; 3], facing: &str) -> Option<[i32; 3]> {
    Some(match facing {
        "north" => [x, y, z - 1],
        "south" => [x, y, z + 1],
        "west" => [x - 1, y, z],
        "east" => [x + 1, y, z],
        "up" => [x, y + 1, z],
        "down" => [x, y - 1, z],
        _ => return None,
    })
}

/// The Totems of Eternity the container at `pos` holds, both halves of a double chest counted.
fn totems_at(host: &dyn Host, level: LevelRef, pos: [i32; 3]) -> usize {
    let other = other_chest_half(host, level, pos);
    totems_in(host, level, pos) + other.map_or(0, |other| totems_in(host, level, other))
}

fn totems_in(host: &dyn Host, level: LevelRef, pos: [i32; 3]) -> usize {
    let Some(data) = host
        .block_entity(level, pos)
        .and_then(|entity| entity.data(host))
    else {
        return 0;
    };
    let Some(Tag::List(items)) = data.get(&"Items".into()) else {
        return 0;
    };
    items
        .iter()
        .filter(|item| {
            matches!(item, Tag::Compound(item)
                if matches!(item.get(&"id".into()), Some(Tag::String(id))
                    if id.to_string_lossy() == ids::TOTEM_OF_ETERNITY))
        })
        .count()
}

/// `ChestBlock.getConnectedDirection`: a left half joins the block clockwise of its facing,
/// a right half the block counter-clockwise.
fn other_chest_half(host: &dyn Host, level: LevelRef, pos: [i32; 3]) -> Option<[i32; 3]> {
    let kind = level.block_property(host, pos, "type")?;
    let facing = level.block_property(host, pos, "facing")?;
    const CLOCKWISE: [&str; 4] = ["north", "east", "south", "west"];
    let index = CLOCKWISE.iter().position(|side| *side == facing)?;
    let side = match kind.as_str() {
        "left" => CLOCKWISE[(index + 1) % 4],
        "right" => CLOCKWISE[(index + 3) % 4],
        _ => return None,
    };
    offset(pos, side)
}
