//! The pictures of the three totems, the filled Eternal Bundle and the Eternal tools. They start from
//! pictures of Minecraft, so the package does not hold them: `assets/minecraft/atlases/items.json`
//! lists the pieces to take and the colors to change, the file of each sprite holds only BMH's own
//! pixels, and the player's own game joins them.

use mod_api::{Identifier, ResourceReader, SpriteSourceOutput, SpriteSourceReadEvent, Tag};

use crate::logic::recolor::{Picture, color, piece, read_png, recolor};

pub const SOURCE: &str = "bmh:recolor";

pub fn read(event: &mut SpriteSourceReadEvent<'_>) {
    if event.source != SOURCE {
        return;
    }
    match make(event.config, event.resources) {
        Ok(Some((sprite, made))) => event.output.push(SpriteSourceOutput::Pixels {
            sprite,
            width: made.width as u32,
            height: made.height as u32,
            rgba: made.rgba,
        }),
        Ok(None) => {}
        Err(error) => eprintln!("[BMH] Could not make an item picture: {error}"),
    }
}

/// `None`: a resource pack has its own picture for this sprite, and that picture stays.
fn make(
    config: &Tag,
    resources: &dyn ResourceReader,
) -> Result<Option<(Identifier, Picture)>, String> {
    let id = |field: &str| {
        text(config.get(field))
            .and_then(|id| Identifier::parse(&id).ok())
            .ok_or(format!("no {field} in {SOURCE}"))
    };
    let (sprite, base) = (id("sprite")?, id("base")?);
    // The files of a stack start with the one of the game or of the mod. The resource packs follow.
    let own = resources.read_stack(&file(&sprite)?);
    if own.len() > 1 {
        return Ok(None);
    }
    // BMH's pixels fit only the game's own picture, whatever the resource packs change.
    let bases = resources.read_stack(&file(&base)?);
    let picture = |id: &Identifier, files: &[Vec<u8>]| {
        let first = files.first().ok_or(format!("{id} is missing"))?;
        read_png(first).map_err(|error| format!("{id}: {error}"))
    };
    let (base, own) = (picture(&base, &bases)?, picture(&sprite, &own)?);
    let Some(Tag::Compound(pairs)) = config.get("colors") else {
        return Err(format!("no colors for {sprite}"));
    };
    let colors = pairs
        .iter()
        .map(|(from, to)| Some((color(&from.to_string_lossy())?, color(&text(Some(to))?)?)))
        .collect::<Option<Vec<_>>>()
        .ok_or(format!("a wrong color for {sprite}"))?;
    let Some(Tag::List(pieces)) = config.get("pieces") else {
        return Err(format!("no pieces for {sprite}"));
    };
    let pieces = pieces
        .iter()
        .map(|tag| piece(&text(Some(tag))?))
        .collect::<Option<Vec<_>>>()
        .ok_or(format!("a wrong piece for {sprite}"))?;
    let made =
        recolor(&base, &pieces, &colors, &own).map_err(|error| format!("{sprite}: {error}"))?;
    Ok(Some((sprite, made)))
}

fn text(tag: Option<&Tag>) -> Option<String> {
    match tag {
        Some(Tag::String(text)) => Some(text.to_string_lossy().into()),
        _ => None,
    }
}

/// The file of a texture id: `bmh:item/x` is `bmh:textures/item/x.png`.
fn file(texture: &Identifier) -> Result<Identifier, String> {
    let path = format!("textures/{}.png", texture.path());
    Identifier::from_parts(texture.namespace(), &path)
        .map_err(|_| format!("{texture} is no texture id"))
}
