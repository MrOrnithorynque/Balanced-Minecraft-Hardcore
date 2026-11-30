// A reader for the two saved files the mod needs from a world: `level.dat` (the hardcore flag)
// and `data/minecraft/game_rules.dat` (the BMH rule values of a Java world). The Horizon SDK has
// no call for either, so this module decodes the gzip stream and the NBT by itself. No game type,
// no dependency. It only reads: a file that does not parse gives None.

/// The most bytes the decoder produces. A world file is far smaller.
const MAX_OUTPUT: usize = 64 * 1024 * 1024;
/// The deepest nesting of compounds and lists the reader follows.
const MAX_DEPTH: usize = 32;

/// A value of an NBT tree. The reader keeps only what the mod reads.
#[derive(Debug, Clone, PartialEq)]
pub enum Tag {
    Byte(i8),
    Text(String),
    Compound(Vec<(String, Tag)>),
    /// Any other tag. The reader skips its content.
    Other,
}

impl Tag {
    /// The child of a compound by name.
    pub fn get(&self, name: &str) -> Option<&Tag> {
        match self {
            Tag::Compound(entries) => entries
                .iter()
                .find(|(key, _)| key == name)
                .map(|(_, tag)| tag),
            _ => None,
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Inflate (RFC 1951), after the structure of zlib's `puff.c`
// ---------------------------------------------------------------------------------------------

struct Bits<'a> {
    data: &'a [u8],
    pos: usize,
    bit: u32,
    count: u32,
}

impl Bits<'_> {
    fn take(&mut self, need: u32) -> Option<u32> {
        while self.count < need {
            let byte = *self.data.get(self.pos)?;
            self.pos += 1;
            self.bit |= u32::from(byte) << self.count;
            self.count += 8;
        }
        let value = self.bit & ((1u32 << need) - 1);
        self.bit >>= need;
        self.count -= need;
        Some(value)
    }
}

struct Huffman {
    /// How many codes have each length (index 0 to 15).
    count: [u16; 16],
    /// The symbols, ordered by code.
    symbol: Vec<u16>,
}

impl Huffman {
    fn new(lengths: &[u8]) -> Option<Self> {
        let mut count = [0u16; 16];
        for &length in lengths {
            *count.get_mut(usize::from(length))? += 1;
        }
        let mut offset = [0u16; 16];
        for length in 1..15 {
            offset[length + 1] = offset[length] + count[length];
        }
        let mut symbol = vec![0u16; lengths.len()];
        for (index, &length) in lengths.iter().enumerate() {
            if length != 0 {
                let slot = &mut offset[usize::from(length)];
                *symbol.get_mut(usize::from(*slot))? = u16::try_from(index).ok()?;
                *slot += 1;
            }
        }
        Some(Self { count, symbol })
    }

    fn decode(&self, bits: &mut Bits<'_>) -> Option<u16> {
        let (mut code, mut first, mut index) = (0i32, 0i32, 0i32);
        for length in 1..16 {
            code |= i32::try_from(bits.take(1)?).ok()?;
            let count = i32::from(self.count[length]);
            if code - count < first {
                let at = usize::try_from(index + (code - first)).ok()?;
                return self.symbol.get(at).copied();
            }
            index += count;
            first = (first + count) << 1;
            code <<= 1;
        }
        None
    }
}

const LENGTH_BASE: [u16; 29] = [
    3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131,
    163, 195, 227, 258,
];
const LENGTH_EXTRA: [u8; 29] = [
    0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0,
];
const DISTANCE_BASE: [u16; 30] = [
    1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537,
    2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577,
];
const DISTANCE_EXTRA: [u8; 30] = [
    0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13,
    13,
];

fn codes(
    bits: &mut Bits<'_>,
    out: &mut Vec<u8>,
    literals: &Huffman,
    distances: &Huffman,
) -> Option<()> {
    loop {
        let symbol = usize::from(literals.decode(bits)?);
        match symbol {
            0..=255 => out.push(symbol as u8),
            256 => return Some(()),
            _ => {
                let symbol = symbol - 257;
                let length = usize::from(*LENGTH_BASE.get(symbol)?)
                    + bits.take(u32::from(*LENGTH_EXTRA.get(symbol)?))? as usize;
                let symbol = usize::from(distances.decode(bits)?);
                let distance = usize::from(*DISTANCE_BASE.get(symbol)?)
                    + bits.take(u32::from(*DISTANCE_EXTRA.get(symbol)?))? as usize;
                if distance > out.len() || out.len() + length > MAX_OUTPUT {
                    return None;
                }
                for _ in 0..length {
                    out.push(out[out.len() - distance]);
                }
            }
        }
        if out.len() > MAX_OUTPUT {
            return None;
        }
    }
}

fn dynamic_tables(bits: &mut Bits<'_>) -> Option<(Huffman, Huffman)> {
    const ORDER: [usize; 19] = [
        16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15,
    ];
    let literal_count = bits.take(5)? as usize + 257;
    let distance_count = bits.take(5)? as usize + 1;
    let code_count = bits.take(4)? as usize + 4;
    if literal_count > 286 || distance_count > 30 {
        return None;
    }
    let mut lengths = [0u8; 320];
    for &slot in &ORDER[..code_count] {
        lengths[slot] = bits.take(3)? as u8;
    }
    let code_table = Huffman::new(&lengths[..19])?;
    let mut lengths = [0u8; 320];
    let total = literal_count + distance_count;
    let mut index = 0;
    while index < total {
        let symbol = code_table.decode(bits)?;
        if symbol < 16 {
            lengths[index] = symbol as u8;
            index += 1;
        } else {
            let (value, repeat) = match symbol {
                16 => (
                    *lengths.get(index.checked_sub(1)?)?,
                    3 + bits.take(2)? as usize,
                ),
                17 => (0, 3 + bits.take(3)? as usize),
                _ => (0, 11 + bits.take(7)? as usize),
            };
            if index + repeat > total {
                return None;
            }
            lengths[index..index + repeat].fill(value);
            index += repeat;
        }
    }
    Some((
        Huffman::new(&lengths[..literal_count])?,
        Huffman::new(&lengths[literal_count..total])?,
    ))
}

/// Inflates a raw deflate stream.
pub fn inflate(data: &[u8]) -> Option<Vec<u8>> {
    let mut bits = Bits {
        data,
        pos: 0,
        bit: 0,
        count: 0,
    };
    let mut out = Vec::new();
    loop {
        let last = bits.take(1)? == 1;
        match bits.take(2)? {
            0 => {
                bits.bit = 0;
                bits.count = 0;
                let header = data.get(bits.pos..bits.pos + 4)?;
                let length = u16::from_le_bytes([header[0], header[1]]);
                let check = u16::from_le_bytes([header[2], header[3]]);
                if check != !length {
                    return None;
                }
                bits.pos += 4;
                out.extend_from_slice(data.get(bits.pos..bits.pos + usize::from(length))?);
                bits.pos += usize::from(length);
            }
            1 => {
                let mut lengths = [8u8; 288];
                lengths[144..256].fill(9);
                lengths[256..280].fill(7);
                let literals = Huffman::new(&lengths)?;
                let distances = Huffman::new(&[5u8; 30])?;
                codes(&mut bits, &mut out, &literals, &distances)?;
            }
            2 => {
                let (literals, distances) = dynamic_tables(&mut bits)?;
                codes(&mut bits, &mut out, &literals, &distances)?;
            }
            _ => return None,
        }
        if out.len() > MAX_OUTPUT {
            return None;
        }
        if last {
            return Some(out);
        }
    }
}

/// The content of a gzip file (RFC 1952). The checksum is not verified.
pub fn gunzip(data: &[u8]) -> Option<Vec<u8>> {
    if data.len() < 18 || data[0] != 0x1f || data[1] != 0x8b || data[2] != 8 {
        return None;
    }
    let flags = data[3];
    let mut pos = 10;
    if flags & 4 != 0 {
        let extra = usize::from(u16::from_le_bytes([*data.get(pos)?, *data.get(pos + 1)?]));
        pos += 2 + extra;
    }
    for flag in [8, 16] {
        if flags & flag != 0 {
            while *data.get(pos)? != 0 {
                pos += 1;
            }
            pos += 1;
        }
    }
    if flags & 2 != 0 {
        pos += 2;
    }
    inflate(data.get(pos..)?)
}

// ---------------------------------------------------------------------------------------------
// NBT
// ---------------------------------------------------------------------------------------------

struct Reader<'a> {
    data: &'a [u8],
    pos: usize,
}

impl<'a> Reader<'a> {
    fn bytes(&mut self, count: usize) -> Option<&'a [u8]> {
        let end = self.pos.checked_add(count)?;
        let slice = self.data.get(self.pos..end)?;
        self.pos = end;
        Some(slice)
    }

    fn u16(&mut self) -> Option<usize> {
        let bytes = self.bytes(2)?;
        Some(usize::from(u16::from_be_bytes([bytes[0], bytes[1]])))
    }

    fn length(&mut self) -> Option<usize> {
        let bytes = self.bytes(4)?;
        let value = i32::from_be_bytes([bytes[0], bytes[1], bytes[2], bytes[3]]);
        usize::try_from(value).ok()
    }

    fn text(&mut self) -> Option<String> {
        let length = self.u16()?;
        Some(String::from_utf8_lossy(self.bytes(length)?).into_owned())
    }

    fn skip(&mut self, count: usize) -> Option<Tag> {
        self.bytes(count)?;
        Some(Tag::Other)
    }

    fn value(&mut self, kind: u8, depth: usize) -> Option<Tag> {
        if depth > MAX_DEPTH {
            return None;
        }
        match kind {
            1 => Some(Tag::Byte(self.bytes(1)?[0] as i8)),
            2 => self.skip(2),
            3 | 5 => self.skip(4),
            4 | 6 => self.skip(8),
            7 => {
                let count = self.length()?;
                self.skip(count)
            }
            8 => Some(Tag::Text(self.text()?)),
            9 => {
                let item = self.bytes(1)?[0];
                let count = self.length()?;
                if item == 0 {
                    return Some(Tag::Other);
                }
                for _ in 0..count {
                    self.value(item, depth + 1)?;
                }
                Some(Tag::Other)
            }
            10 => {
                let mut entries = Vec::new();
                loop {
                    let item = self.bytes(1)?[0];
                    if item == 0 {
                        return Some(Tag::Compound(entries));
                    }
                    let name = self.text()?;
                    entries.push((name, self.value(item, depth + 1)?));
                }
            }
            11 => {
                let count = self.length()?;
                self.skip(count.checked_mul(4)?)
            }
            12 => {
                let count = self.length()?;
                self.skip(count.checked_mul(8)?)
            }
            _ => None,
        }
    }
}

/// The root compound of an uncompressed NBT file.
pub fn parse_nbt(data: &[u8]) -> Option<Tag> {
    let mut reader = Reader { data, pos: 0 };
    if reader.bytes(1)?[0] != 10 {
        return None;
    }
    reader.text()?;
    reader.value(10, 0)
}

/// The root compound of a `.dat` file: gzip as Java writes it, or plain NBT.
pub fn read_dat(data: &[u8]) -> Option<Tag> {
    match gunzip(data) {
        Some(raw) => parse_nbt(&raw),
        None => parse_nbt(data),
    }
}

// ---------------------------------------------------------------------------------------------
// What the mod reads
// ---------------------------------------------------------------------------------------------

/// True when the `level.dat` of a world says it is hardcore. Minecraft 26 writes
/// `Data.difficulty_settings.hardcore`, older versions `Data.hardcore`. A file that does not read
/// counts as not hardcore: the mod then acts as in a normal world.
pub fn level_is_hardcore(level_dat: &[u8]) -> bool {
    let Some(root) = read_dat(level_dat) else {
        return false;
    };
    let Some(data) = root.get("Data") else {
        return false;
    };
    let flag = data
        .get("difficulty_settings")
        .and_then(|settings| settings.get("hardcore"))
        .or_else(|| data.get("hardcore"));
    matches!(flag, Some(Tag::Byte(value)) if *value != 0)
}

/// The value of a key in the `data` compound of a `game_rules.dat` file, for
/// `settings::import_rules`.
pub fn saved_rule(game_rules_dat: &Tag, key: &str) -> Option<super::settings::Saved> {
    use super::settings::Saved;
    match game_rules_dat.get("data")?.get(key)? {
        Tag::Text(text) => Some(Saved::Text(text.clone())),
        Tag::Byte(byte) => Some(Saved::Byte(*byte)),
        _ => Some(Saved::Other),
    }
}

/// The BMH rules of a Java world from the bytes of its `game_rules.dat`. None when the file does
/// not read or holds no BMH rule.
pub fn import_game_rules(game_rules_dat: &[u8]) -> Option<super::settings::Rules> {
    let tag = read_dat(game_rules_dat)?;
    super::settings::import_rules(|key| saved_rule(&tag, key))
}

#[cfg(test)]
mod tests {
    use super::*;
    use super::super::contract::Rule;

    /// The entries of a compound, each as a tag type byte then its payload, then the end byte.
    fn compound(entries: Vec<(&str, Vec<u8>)>) -> Vec<u8> {
        let mut out = Vec::new();
        for (name, body) in entries {
            out.push(body[0]);
            out.extend_from_slice(&(name.len() as u16).to_be_bytes());
            out.extend_from_slice(name.as_bytes());
            out.extend_from_slice(&body[1..]);
        }
        out.push(0);
        out
    }

    fn named_root(body: Vec<u8>) -> Vec<u8> {
        let mut out = vec![10, 0, 0];
        out.extend(body);
        out
    }

    fn text_tag(text: &str) -> Vec<u8> {
        let mut out = vec![8];
        out.extend_from_slice(&(text.len() as u16).to_be_bytes());
        out.extend_from_slice(text.as_bytes());
        out
    }

    fn compound_tag(entries: Vec<(&str, Vec<u8>)>) -> Vec<u8> {
        let mut out = vec![10];
        out.extend(compound(entries));
        out
    }

    /// A gzip file of one stored deflate block.
    fn stored_gzip(raw: &[u8]) -> Vec<u8> {
        let mut out = vec![0x1f, 0x8b, 8, 0, 0, 0, 0, 0, 0, 255, 1];
        out.extend_from_slice(&(raw.len() as u16).to_le_bytes());
        out.extend_from_slice(&(!(raw.len() as u16)).to_le_bytes());
        out.extend_from_slice(raw);
        out.extend_from_slice(&[0; 8]);
        out
    }

    fn level(entries: Vec<(&str, Vec<u8>)>) -> Vec<u8> {
        named_root(compound(vec![("Data", compound_tag(entries))]))
    }

    // Made with Python: gzip.compress(b"hello hello hello hello hello world\n" * 3, mtime=0).
    // One fixed Huffman block with back references.
    const FIXED_GZIP: [u8; 38] = [
        0x1f, 0x8b, 0x08, 0x00, 0x00, 0x00, 0x00, 0x00, 0x02, 0xff, 0xcb, 0x48, 0xcd, 0xc9, 0xc9,
        0x57, 0xc8, 0xc0, 0x41, 0x96, 0xe7, 0x17, 0xe5, 0xa4, 0x70, 0x65, 0x50, 0x49, 0x0d, 0x00,
        0xa8, 0x75, 0x1a, 0x2a, 0x6c, 0x00, 0x00, 0x00,
    ];

    // Made with Python: gzip.compress(" ".join("word%d" % ((i * 7919) % 97) for i in range(200)),
    // mtime=0). One dynamic Huffman block.
    const DYNAMIC_GZIP: [u8; 210] = [
        0x1f, 0x8b, 0x08, 0x00, 0x00, 0x00, 0x00, 0x00, 0x02, 0xff, 0xed, 0xd2, 0xc1, 0x6d, 0x05,
        0x21, 0x0c, 0x40, 0xc1, 0x56, 0x52, 0x42, 0x30, 0xf6, 0x62, 0xfa, 0xc9, 0x3d, 0x52, 0x2e,
        0xbf, 0xfd, 0x44, 0x0c, 0x4d, 0x44, 0xfa, 0x97, 0xb5, 0x1e, 0x87, 0x61, 0x97, 0xe5, 0xf5,
        0xfd, 0xf3, 0xf5, 0xf9, 0xf1, 0xfa, 0x7b, 0x3e, 0x71, 0x46, 0xac, 0x33, 0x7a, 0x9f, 0x51,
        0x79, 0xc6, 0x50, 0x3d, 0xce, 0xc8, 0xc7, 0xa2, 0x5a, 0xf3, 0x8c, 0xd9, 0x06, 0xab, 0x04,
        0x79, 0x93, 0x8b, 0x1c, 0xaa, 0xc9, 0x49, 0x1e, 0x6a, 0x91, 0x93, 0x2c, 0x9e, 0x0b, 0x93,
        0x37, 0xf9, 0x21, 0x87, 0x6a, 0x72, 0x91, 0x87, 0x5a, 0xe4, 0x24, 0x8b, 0x05, 0x9e, 0xf7,
        0x03, 0x50, 0xe0, 0xb0, 0xcd, 0x06, 0x17, 0x38, 0x54, 0x83, 0x13, 0x3c, 0xd4, 0x02, 0xcf,
        0xbb, 0x0d, 0x0b, 0x3c, 0xc9, 0x9b, 0x5c, 0xe4, 0x50, 0x4d, 0x2e, 0xf2, 0x50, 0x8b, 0x9c,
        0x57, 0x66, 0x81, 0xe7, 0x7d, 0xff, 0x7b, 0x18, 0xe4, 0x50, 0x4d, 0x2e, 0xf2, 0x50, 0x4d,
        0x4e, 0xf2, 0x50, 0x8b, 0x3c, 0xef, 0x2f, 0x60, 0x91, 0xc3, 0x3e, 0x9b, 0x5c, 0xe4, 0x50,
        0x4d, 0x4e, 0xf2, 0x50, 0x8b, 0x9c, 0xf7, 0xa4, 0x58, 0xe0, 0x49, 0xde, 0xe4, 0x22, 0x87,
        0x6a, 0x72, 0x91, 0x87, 0x5a, 0xe4, 0xbc, 0x67, 0x63, 0x0d, 0x3c, 0xc9, 0xef, 0xcb, 0xf9,
        0xbe, 0x9c, 0xff, 0xfa, 0x72, 0xfe, 0x02, 0x98, 0xb1, 0x62, 0x5b, 0x62, 0x05, 0x00, 0x00,
    ];

    #[test]
    fn a_fixed_huffman_stream_inflates() {
        let raw = gunzip(&FIXED_GZIP).expect("gzip");
        assert_eq!(raw, b"hello hello hello hello hello world\n".repeat(3));
    }

    #[test]
    fn a_dynamic_huffman_stream_inflates() {
        let raw = gunzip(&DYNAMIC_GZIP).expect("gzip");
        let expected = (0..200u32)
            .map(|i| format!("word{}", (i * 7919) % 97))
            .collect::<Vec<_>>()
            .join(" ");
        assert_eq!(raw, expected.as_bytes());
    }

    #[test]
    fn a_stored_block_inflates() {
        assert_eq!(gunzip(&stored_gzip(b"abc")), Some(b"abc".to_vec()));
    }

    #[test]
    fn a_broken_stream_gives_none() {
        assert_eq!(gunzip(&FIXED_GZIP[..24]), None);
        assert_eq!(gunzip(&DYNAMIC_GZIP[..100]), None);
        assert_eq!(gunzip(b"not gzip at all, not gzip at all"), None);
        assert_eq!(inflate(&[0x07]), None);
    }

    #[test]
    fn the_hardcore_flag_of_26_is_read() {
        let settings = compound_tag(vec![("hardcore", vec![1, 1]), ("locked", vec![1, 0])]);
        let hard = level(vec![("difficulty_settings", settings)]);
        assert!(level_is_hardcore(&hard));
        assert!(level_is_hardcore(&stored_gzip(&hard)));
        let settings = compound_tag(vec![("hardcore", vec![1, 0])]);
        let normal = level(vec![("difficulty_settings", settings)]);
        assert!(!level_is_hardcore(&stored_gzip(&normal)));
    }

    #[test]
    fn the_old_hardcore_flag_is_read() {
        assert!(level_is_hardcore(&level(vec![("hardcore", vec![1, 1])])));
        assert!(!level_is_hardcore(&level(vec![("hardcore", vec![1, 0])])));
    }

    #[test]
    fn a_missing_or_broken_level_is_not_hardcore() {
        assert!(!level_is_hardcore(&[]));
        assert!(!level_is_hardcore(b"garbage"));
        assert!(!level_is_hardcore(&level(vec![("LevelName", text_tag("w"))])));
    }

    #[test]
    fn the_reader_skips_tags_it_does_not_keep() {
        // Every other tag type sits before the flag.
        let list = vec![9, 3, 0, 0, 0, 2, 0, 0, 0, 1, 0, 0, 0, 2];
        let empty_list = vec![9, 0, 0, 0, 0, 0];
        let ints = vec![11, 0, 0, 0, 1, 0, 0, 0, 9];
        let longs = vec![12, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 9];
        let long = vec![4, 0, 0, 0, 0, 0, 0, 0, 5];
        let double = vec![6, 0, 0, 0, 0, 0, 0, 0, 0];
        let float = vec![5, 0, 0, 0, 0];
        let short = vec![2, 0, 1];
        let bytes = vec![7, 0, 0, 0, 2, 7, 7];
        let inner = compound_tag(vec![("x", vec![3, 0, 0, 0, 1])]);
        let settings = compound_tag(vec![("hardcore", vec![1, 1])]);
        let world = level(vec![
            ("list", list),
            ("empty", empty_list),
            ("ints", ints),
            ("longs", longs),
            ("long", long),
            ("double", double),
            ("float", float),
            ("short", short),
            ("bytes", bytes),
            ("inner", inner),
            ("difficulty_settings", settings),
        ]);
        assert!(level_is_hardcore(&world));
    }

    #[test]
    fn the_saved_rules_of_a_java_world_are_imported() {
        // A 26.1 id as a byte, an older name as text, and a rule of the game.
        let rules = compound_tag(vec![
            ("bmh:random_death_spawn_point", vec![1, 0]),
            ("displayTextOnRespawn", text_tag("false")),
            ("minecraft:other", vec![3, 0, 0, 0, 1]),
        ]);
        let file = named_root(compound(vec![("data", rules)]));
        let imported = import_game_rules(&stored_gzip(&file)).expect("rules");
        assert!(!imported.get(Rule::RandomDeathSpawnPoint));
        assert!(!imported.get(Rule::DisplayTextOnRespawn));
        assert!(imported.get(Rule::FoodAndHealthRegenOnWakeUp));
        assert!(imported.get(Rule::RemoveCoordinatesInSurvival));
    }

    #[test]
    fn a_file_with_no_bmh_rule_imports_nothing() {
        let rules = compound_tag(vec![("minecraft:other", vec![1, 0])]);
        let file = named_root(compound(vec![("data", rules)]));
        assert!(import_game_rules(&file).is_none());
        assert!(import_game_rules(b"garbage").is_none());
    }
}
