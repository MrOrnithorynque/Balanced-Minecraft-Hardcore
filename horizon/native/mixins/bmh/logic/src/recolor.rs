// The pictures of BMH that start from a picture of the player's own game, with no game type:
// a PNG reader, and the change of colors with BMH's own pixels on top.
// The package holds only the color pairs and BMH's own pixels, never the game's picture.

/// The largest side of a picture that the reader accepts.
const MAX_SIDE: usize = 1024;

/// A picture: rows from the top, four bytes (red, green, blue, alpha) a pixel.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Picture {
    pub width: usize,
    pub height: usize,
    pub rgba: Vec<u8>,
}

/// Reads a color such as `41e67f`.
pub fn color(text: &str) -> Option<[u8; 3]> {
    if text.len() != 6 || !text.bytes().all(|digit| digit.is_ascii_hexdigit()) {
        return None;
    }
    let value = u32::from_str_radix(text, 16).ok()?;
    let [_, red, green, blue] = value.to_be_bytes();
    Some([red, green, blue])
}

/// A rectangle of the game's picture and its place in BMH's picture.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Piece {
    pub from: [usize; 2],
    pub size: [usize; 2],
    pub to: [usize; 2],
}

/// Reads a piece such as `2 6 10 9 0 7`: x, y, width and height in the game's picture, then x and y
/// in BMH's picture.
pub fn piece(text: &str) -> Option<Piece> {
    let numbers: Vec<usize> = text
        .split(' ')
        .map(|number| number.parse().ok().filter(|number| *number <= MAX_SIDE))
        .collect::<Option<_>>()?;
    let &[x, y, width, height, to_x, to_y] = numbers.as_slice() else {
        return None;
    };
    Some(Piece {
        from: [x, y],
        size: [width, height],
        to: [to_x, to_y],
    })
}

/// Puts the pieces of `base` in a clear picture with the size of `own`, changes the listed colors,
/// then puts each filled pixel of `own` on top. A color that is not in the list stays.
/// A clear pixel of a piece or of `own` changes nothing.
pub fn recolor(
    base: &Picture,
    pieces: &[Piece],
    colors: &[([u8; 3], [u8; 3])],
    own: &Picture,
) -> Result<Picture, &'static str> {
    let mut made = Picture {
        rgba: vec![0; own.rgba.len()],
        ..*own
    };
    for Piece { from, size, to } in pieces {
        if from[0] + size[0] > base.width
            || from[1] + size[1] > base.height
            || to[0] + size[0] > own.width
            || to[1] + size[1] > own.height
        {
            return Err("a piece is outside a picture");
        }
        for y in 0..size[1] {
            for x in 0..size[0] {
                let at = ((from[1] + y) * base.width + from[0] + x) * 4;
                let pixel = &base.rgba[at..at + 4];
                if pixel[3] != 0 {
                    let at = ((to[1] + y) * own.width + to[0] + x) * 4;
                    made.rgba[at..at + 4].copy_from_slice(pixel);
                }
            }
        }
    }
    for (pixel, own) in made.rgba.chunks_exact_mut(4).zip(own.rgba.chunks_exact(4)) {
        if own[3] != 0 {
            pixel.copy_from_slice(own);
        } else if let Some((_, to)) = colors.iter().find(|(from, _)| pixel[..3] == from[..]) {
            pixel[..3].copy_from_slice(to);
        }
    }
    Ok(made)
}

/// Reads a PNG file with 1 to 8 bits a channel and no interlace.
/// All the item pictures of the game have this form.
pub fn read_png(file: &[u8]) -> Result<Picture, &'static str> {
    const CUT: &str = "the PNG file is cut";
    let mut rest = file
        .strip_prefix(b"\x89PNG\r\n\x1a\n")
        .ok_or("not a PNG file")?;
    let (mut header, mut palette, mut clear, mut packed) = (&[][..], &[][..], &[][..], Vec::new());
    loop {
        let (length, after) = rest.split_first_chunk::<4>().ok_or(CUT)?;
        let (kind, after) = after.split_first_chunk::<4>().ok_or(CUT)?;
        let length = u32::from_be_bytes(*length) as usize;
        let data = after.get(..length).ok_or(CUT)?;
        match kind {
            b"IHDR" => header = data,
            b"PLTE" => palette = data,
            b"tRNS" => clear = data,
            b"IDAT" => packed.extend_from_slice(data),
            b"IEND" => break,
            _ => {}
        }
        // Four bytes of checksum follow the data.
        rest = after.get(length + 4..).ok_or(CUT)?;
    }
    let &[w0, w1, w2, w3, h0, h1, h2, h3, depth, kind, _, _, interlace] = header else {
        return Err("the PNG header is wrong");
    };
    let width = u32::from_be_bytes([w0, w1, w2, w3]) as usize;
    let height = u32::from_be_bytes([h0, h1, h2, h3]) as usize;
    let channels = match kind {
        0 | 3 => 1,
        4 => 2,
        2 => 3,
        6 => 4,
        _ => return Err("the PNG color type is wrong"),
    };
    let depth = usize::from(depth);
    if !(1..=MAX_SIDE).contains(&width) || !(1..=MAX_SIDE).contains(&height) {
        return Err("the PNG size is wrong");
    }
    if interlace != 0 || !matches!(depth, 1 | 2 | 4 | 8) || (channels > 1 && depth != 8) {
        return Err("this PNG form is not supported");
    }
    let row = (width * channels * depth).div_ceil(8);
    // Two bytes of zlib header come first.
    let mut rows = inflate(packed.get(2..).ok_or(CUT)?, (row + 1) * height)?;
    unfilter(&mut rows, row, channels)?;

    let top = (1_usize << depth) - 1;
    let mut rgba = Vec::with_capacity(width * height * 4);
    for line in rows.chunks_exact(row + 1).map(|line| &line[1..]) {
        for x in 0..width {
            let sample = |channel: usize| {
                let bit = (x * channels + channel) * depth;
                usize::from(line[bit / 8]) >> (8 - depth - bit % 8) & top
            };
            let byte = |channel: usize| (sample(channel) * 255 / top) as u8;
            // For the types with no alpha, `tRNS` names one clear color, two bytes a channel.
            let alpha = |channels: usize| {
                let named = clear.len() == channels * 2
                    && (0..channels).all(|c| usize::from(clear[c * 2 + 1]) == sample(c));
                if named { 0 } else { 255 }
            };
            rgba.extend_from_slice(&match kind {
                0 => [byte(0), byte(0), byte(0), alpha(1)],
                2 => [byte(0), byte(1), byte(2), alpha(3)],
                3 => {
                    let index = sample(0);
                    let color = palette
                        .get(index * 3..index * 3 + 3)
                        .ok_or("the PNG palette is too short")?;
                    let alpha = clear.get(index).copied().unwrap_or(255);
                    [color[0], color[1], color[2], alpha]
                }
                4 => [byte(0), byte(0), byte(0), byte(1)],
                _ => [byte(0), byte(1), byte(2), byte(3)],
            });
        }
    }
    Ok(Picture {
        width,
        height,
        rgba,
    })
}

/// Undoes the row filters of PNG. Each row of `rows` starts with the number of its filter.
fn unfilter(rows: &mut [u8], row: usize, step: usize) -> Result<(), &'static str> {
    for start in (0..rows.len()).step_by(row + 1) {
        let filter = rows[start];
        for x in 1..=row {
            let at = start + x;
            let left = if x > step { rows[at - step] } else { 0 };
            let up = if start > 0 { rows[at - row - 1] } else { 0 };
            let corner = if start > 0 && x > step {
                rows[at - row - 1 - step]
            } else {
                0
            };
            let guess = match filter {
                0 => 0,
                1 => left,
                2 => up,
                3 => ((u16::from(left) + u16::from(up)) / 2) as u8,
                4 => {
                    let sum = i16::from(left) + i16::from(up) - i16::from(corner);
                    let far = |value: u8| (sum - i16::from(value)).abs();
                    if far(left) <= far(up) && far(left) <= far(corner) {
                        left
                    } else if far(up) <= far(corner) {
                        up
                    } else {
                        corner
                    }
                }
                _ => return Err("the PNG row filter is wrong"),
            };
            rows[at] = rows[at].wrapping_add(guess);
        }
    }
    Ok(())
}

/// Reads bits from the lowest bit of each byte (RFC 1951).
struct Bits<'a> {
    data: &'a [u8],
    at: usize,
}

impl Bits<'_> {
    fn take(&mut self, count: usize) -> Result<usize, &'static str> {
        let mut value = 0;
        for bit in 0..count {
            let byte = self.data.get(self.at / 8).ok_or("the PNG data is cut")?;
            value |= usize::from(byte >> (self.at % 8) & 1) << bit;
            self.at += 1;
        }
        Ok(value)
    }
}

/// A Huffman table: how many codes each length has, and the symbols in the order of their codes.
struct Codes {
    counts: [usize; 16],
    symbols: Vec<usize>,
}

impl Codes {
    fn new(lengths: &[usize]) -> Self {
        let mut counts = [0; 16];
        for &length in lengths {
            counts[length] += 1;
        }
        counts[0] = 0;
        let mut symbols: Vec<usize> = (0..lengths.len()).filter(|&s| lengths[s] > 0).collect();
        symbols.sort_by_key(|&symbol| lengths[symbol]);
        Self { counts, symbols }
    }

    fn read(&self, bits: &mut Bits<'_>) -> Result<usize, &'static str> {
        let (mut code, mut first, mut index) = (0, 0, 0);
        for count in &self.counts[1..] {
            code |= bits.take(1)?;
            if code < first + count {
                let symbol = self.symbols.get(index + code - first);
                return symbol.copied().ok_or("the PNG data is wrong");
            }
            index += count;
            first = (first + count) << 1;
            code <<= 1;
        }
        Err("the PNG data is wrong")
    }
}

/// Unpacks a deflate stream (RFC 1951) that must give exactly `size` bytes.
fn inflate(data: &[u8], size: usize) -> Result<Vec<u8>, &'static str> {
    const WRONG: &str = "the PNG data is wrong";
    const LENGTH_ORDER: [usize; 19] = [
        16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15,
    ];
    let mut bits = Bits { data, at: 0 };
    let mut out = Vec::with_capacity(size);
    let mut last = false;
    while !last {
        last = bits.take(1)? == 1;
        let (literals, distances) = match bits.take(2)? {
            0 => {
                bits.at = bits.at.next_multiple_of(8);
                let length = bits.take(16)?;
                if bits.take(16)? != length ^ 0xffff || out.len() + length > size {
                    return Err(WRONG);
                }
                for _ in 0..length {
                    out.push(bits.take(8)? as u8);
                }
                continue;
            }
            1 => {
                let mut lengths = [8; 288];
                lengths[144..256].fill(9);
                lengths[256..280].fill(7);
                (Codes::new(&lengths), Codes::new(&[5; 30]))
            }
            2 => {
                let literals = bits.take(5)? + 257;
                let distances = bits.take(5)? + 1;
                let mut order = [0; 19];
                for &symbol in &LENGTH_ORDER[..bits.take(4)? + 4] {
                    order[symbol] = bits.take(3)?;
                }
                let order = Codes::new(&order);
                let mut lengths = Vec::with_capacity(literals + distances);
                while lengths.len() < literals + distances {
                    let (value, times) = match order.read(&mut bits)? {
                        16 => (*lengths.last().ok_or(WRONG)?, bits.take(2)? + 3),
                        17 => (0, bits.take(3)? + 3),
                        18 => (0, bits.take(7)? + 11),
                        length => (length, 1),
                    };
                    lengths.extend(std::iter::repeat_n(value, times));
                }
                if lengths.len() != literals + distances {
                    return Err(WRONG);
                }
                let (literals, distances) = lengths.split_at(literals);
                (Codes::new(literals), Codes::new(distances))
            }
            _ => return Err(WRONG),
        };
        loop {
            let symbol = literals.read(&mut bits)?;
            if symbol == 256 {
                break;
            }
            if symbol < 256 {
                out.push(symbol as u8);
            } else {
                let length = match symbol - 257 {
                    code @ 0..=7 => code + 3,
                    28 => 258,
                    code @ 8..=27 => {
                        let extra = code / 4 - 1;
                        ((4 + code % 4) << extra) + 3 + bits.take(extra)?
                    }
                    _ => return Err(WRONG),
                };
                let distance = match distances.read(&mut bits)? {
                    code @ 0..=3 => code + 1,
                    code @ 4..=29 => {
                        let extra = code / 2 - 1;
                        ((2 + code % 2) << extra) + 1 + bits.take(extra)?
                    }
                    _ => return Err(WRONG),
                };
                let from = out.len().checked_sub(distance).ok_or(WRONG)?;
                for at in from..from + length {
                    out.push(out[at]);
                }
            }
            if out.len() > size {
                return Err(WRONG);
            }
        }
    }
    if out.len() == size {
        Ok(out)
    } else {
        Err("the PNG data has the wrong size")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    // The test pictures are patterns that Python made for these tests.
    /// Name, file as hexadecimal text, bits a channel, PNG color type.
    #[rustfmt::skip]
    const PATTERNS: &[(&str, &str, u32, u8)] = &[
        ("stored", "89504e470d0a1a0a0000000d494844520000001d0000000f010000000030f6f9320000002b494441547801014b00b4ff005555555001ff0000f9025656565803d555555104560000fb00fffffff801550000fb023fc35f5d0000002b49444154aaaaaaa803d6ababaa04aa0000f9005555555001ff0000f9025656565803d555555104560000fb2ab31c0787abd4060000000049454e44ae426082", 1, 0),
        ("fixed codes", "89504e470d0a1a0a0000000d494844520000001d0000000f010000000030f6f9320000001e49444154780163080d0d0d60fccfc0f093292c2c2c82f96a6868204b1803c36f86fff0c47cd60000001f49444154ffffff600c05b29856ad5ab582f9daead5ab585601d531e0d201002ab31c071a85ff950000000049454e44ae426082", 1, 0),
        ("palette, 4 bits", "89504e470d0a1a0a0000000d494844520000001d0000000f0403000000eaa3d9ac00000030504c54450000ff0905fe120afd1b0ffc2414fb2d19fa361ef93f23f84828f7512df65a32f56337f46c3cf37541f27e46f1874bf0f1935d9d0000000274524e5300809b2b4e18000000584944415478da63603ecd7d18811918ab6f25dd4a7a95740b0c5f053365cc5a73ef83904a188436607e7565e3376781b746fd60fa054b86c309870f06271c7680e9bd0cd673cb6f6e16fd1f08a13f302e6ef983047f325574ed39f7412b50b37c0000005849444154c8240c421b30976dfc7658e2ad557d08983666a900da6b2064c29704a60d1892f31fbf47e0078cb7e596c94d03e265607a3e5346d71ab07910da807956dde1194fadf87d0cc1341b0b48fc8f105fd81f306d0000c54b77aae57b71ef0000000049454e44ae426082", 4, 3),
        ("gray, 2 bits", "89504e470d0a1a0a0000000d494844520000001d0000000f0200000000775683e2000000294944415478da6330860006c6af0c60709ae918041c60567808068758b641a4ce327c8580038cbb212247990e41c8ef04770000002a49444154c001e6afb7c1e038cb21a8390cbb21a081b116227298691b041c60be9308066e2cc7a0e600007df13a0fbfdd883f0000000049454e44ae426082", 2, 0),
        ("red green blue", "89504e470d0a1a0a0000000d494844520000001d0000000f080200000097ef53c8000002024944415478da636090b7635676e6d10f9276ce3688eff36ede9db3fed3e4c7c607e4eb3e275fd6596f94cd3c7b433cdfefc3dd3efa428b172f06aa4f5efcf88cfe24ebc3de40716de6db6bd66f324e9e0c541ffcb8f8cdfaa2eee66aa0398cec6aae2cac6c5cbc0202a25262b22a32aa7a4aba161aa64e7ab63e26ae6156be090ea1596eb1253ea97541b91d11a593e26ae7a4b42ecbeadd50307557d9dc23354bcf35adbdd1b1f551dfde37538e7e9b759661c155ae65774598d8d9d9393838383939b9b8b8b8b9b9797878787979f9f8f8f8f9f9050404040505858484848585454444444545c5c4c4c4c5c5252424242525a5a4a4a4a5a5656464646565e5e4e4e4e5e515141414151595949494959599f9e474810673f3f0f1090a0b894a8a4ac949ca2d9151d65450d75fac63a26e60a5b5d55ecff2e8463b2fd343172cdc43f79cbe6d1ff0c0f94a9a5be46bafd88fbe8fbe05a6d584643746bc678ffec273bf4228a956fc19a32c0b3bd8c144b9b700c9bd13e0ee7d232bfb1decdef70acf7f2a7e605652e25df9409c41d92951db3bdb32a6deb7746efab4a3edfbbfaffd607c53b3923beba4f366e54696f6a3b15ff9f7e5c6abbfdf3aa31a684df1a48db7a5a33dd7f0ef753d6bfe6ceaf6fe745b07e7933f35a377497e6e169e18226eaaab7a9fcf9651cb3383938b9b5f4854544a5e5a495351cb58ddc856d7caddd829d0d22bbc55cc960000020249444154da3e28d5352adf3ba93230ab39bca837b66a7a72d3c2ccaed5f993b696ceda5fbde864e3aacbed9beef6ee7a3ef9d0c799a77ecfbfc4baf416ffea4792348b37057d7ba081bcfc0282c2622212d212320ba517aac9abea286919aae96dd7dc6ca36b7e68838dbbc981b3e6ae41bb4fdeb0f38b3d74e9b16bf80bcfdbef7c1e1407a4fc0c7ef9effa5b96a822ce7b65fc89bf459efe977ac122cf82d7bd7110f7fa01dd9b0b726f02d4bdeb40ee9d0b71ef3559d93f7272ecf2f25f1414fe295ee558f14f48995d86c12db525b878725ae79afae5e7e79dfd73f8b7f13bc312f9fcfd615b452633175f8bbc23bfdd3f4ff6cce1ee6039c627f5f5f5cf585582275f3ea6d9637fdc7f5fae8cb3f4e77317afc4f7efff16ba65b2f266b39f7bee5f3f0fcc238cbe39dd7cfc0222e25252f22a0aea7a6afa163ae64e46f63e16ee6176fe092ee1595ef12501e97561f91d31e59392eae764b42fcbebdf50327d57d5fc230dcbcfb5adbfd1b3fdd1a4fd6f661cff36ef3cc392eb5cabee8b6c782e47b37833740c009a048c3561310971a97952f395e7296b2a6ae8a9ea6cd1d868a9636aaf6fe562bccfcbccd97fd7f1abb63e51072f3c70097dea7133db3bee837fd2b7a0e7bfafbd668c2c68bbfba527e1e7c4277fa73f6792c966536221debdf158dcfb5a46e69bac2ca39c1c8ffca99f0a1f9997ffe255621657e6510400331089bf0baea1980000000049454e44ae426082", 8, 2),
        ("gray and alpha", "89504e470d0a1a0a0000000d494844520000001d0000000f0804000000b2840c14000001534944415478da6360906756e6d197763688f76ece593ff9f101f9cfc93aebb39937c4ff3eeca3bf7831837cf2e233fad68737c46b33af596f9c7c403ef8f19bf5ddcd06f18cec6a2cac5cbc02a262b232aa4aba1aa67ab626ae56be0ea16eb13ea941b911a571b529ad59bd0553cbe6d62c6d5adbb1b56fef94a3b3ce2eb8baec2e133b3b07072727171737370f0f2f2f1f1f3fbf8080a0a09090b0b08888a8a89898b8b88484a4a49494b4b48c8cacac9c9cbcbc8282a2a29292b232339f1c3b07370f9fa090a8a894a49c8cb282fa621d7503adad7a961bed4c0f59b8ef396d1fe07cc52dd22bd6f751605a4876c4fbe82ff72b926a9f31b2b003adc5696b01d4d60928b63e57fca0a4b4f20183b293b6b7658c6f69fab4f6fd6b3fdcd4e4ce72dedcc87234967f5fbcfad6198282c5936e4b7baed9eb6afe6c7bbfadc3c99fd1bb3e374f0c31d5bdcfc7a8e5c9c9c52f242a25ada4a8dce7791c0000015449444154a56ea46b65ec64e9651fe41ae59d1498155e145b95dc94d9953fa97456f5a2c655ed9b7a774d3e34f3d4fc4b4b6fad7e44493029e87371f1f20b0a8b4848c8482f945755d252d3d3dcac6bbec1c6e480b9ebee93767e872eb9867bdef679109012fcf2fadba8a27b6589bf9ffe7fc1c282cb563f61915c51d10498ad73516cbdbae29f323b835b6a70715a67fdf279670fff7e67289f1fb67532f3b548f9ed79b287bbe518ebeb9fb1064f3ea6697f7c5faeb3f4b98bf1fddf42272b9bfdbc7fbd6f2fa36f0e1fbf88b894bc82ba9abe8eb991bd85bb9dbf4bb8577c407a587e4c79527d467b5e7fc9f4aaf90dcbdbd6f76c9fb47fc6f179e7975c5f757fc3734a82c9d09187574050584c5c4a6afe3c65450d551d8d8d3aa6fa56c6fbcc9c771db7f53978c125d4e3a6779c7f52d0f36baf230bee7e49f8f9e4ef73a66c36167cb6c663b3f594c2c7e5bf9480d90d001de1fcd6e5342f1d0000000049454e44ae426082", 8, 4),
        ("red green blue alpha", "89504e470d0a1a0a0000000d494844520000001d0000000f0806000000188dc49f000002994944415478dac5d46950136700c6f1c404c395832410926cb249d61002210102726888120e8120080645e4904394805802564545c58a16f120b5580f28e2558f8262868a221644061551514191c28082162a50208850da379d8e33eda7b65ffc7dddd97df73ff3cc8b42c15ed1184491602e09cb622ad45ac7d8fd3541b9d74753cb7f75d5f64a736fc1db3a47135a15a272679d1a734c5a114ba899aacf0f574ac8e36580e1fd84b25ee4bea4707c5e7d50abe1b93da6a3f262f9159d34415b6f783fbc5783192ccf70cdcfcdd618be8fc6d9f826628d66e34cf1240ac992015bb1e6d8437cb11bcfc15d61ebea1d229629a35c7c23923d83e3340b5429397ed199f9caa46d4561697bca96671596c76c3d7e3df18b338d290515adeb0f57776d38717b60cbe907133b2fb563f6e87a88fb6b06995f35e805479b51d26f9f9acacf74528366e10063c0043005cc0073000f10002240022c00324001a880256005d0006b800e30002600012c800dc00007e0023c00013004b6830c9c6a62664e20122c2856644b3a64c96097d1d9a784102274e4082473cb442e3281a3a7c24e27bf2bf66808bdec15d8e65af7b0d3dd5f9578e35ec7cff2d0ee11c593d5137e91033381d123bb827bf4f94b566f39b454bde3c8f2211c3b6acc9cdfb5916c1fbf95e6dc8766fd80c5fd95fa1f4b8f5aaeff47e941fa3b103a05428d2168f0038b35311b8492617888cde99fe4708731a014cffbae9b86a010ef55dbed83d4f91e2b734e06679d6848feba612caf7642726958bae1b9705393594a93ada212d1eec0e69936448f17106fa641b182a12add91ec18c38f680a2f3fec60461d0bb848cca8f16d56b9f51df6a93a902c972d50f8354d0a23a3aae91b477329658796d25eb83af0595d04592ada2e604d9e89a99939916c690d763487c9133aee7651f9000002994944415472eda4f305ceb2450e9efe4ba5de4be23c02a352e561491b7d57a4ef0a8adf7470494aeef1651905e7a237175d4dd8597a6bed9717eea717eadab38ed6beca3ed934bce37ceb74de954ee382ea7eaab66e84f3cddd2951c96323f7d32f883e177ae8a19f66481c897cb1e1283c9144063bb2a65a334baca1523eb3d44604f345ce3c3ba76b36e22ab9b072fe1d07b73a65c57cff56975bcd916ebe61ddd79bdafbbc1647a7d53deed5f82e7bf321a0e31d4ad9adc185264ee2c3dfce50db7ec132566498707fda4014ac9aa28a5fffce70798385e761ff4569028914f3b174b1a134edcfd20b711f4bbf37948e324e305020140f41cf7e67b1a6cdd86c1c0d86c740e90c87fbd4987b6e86cc43701082f24bda5516aed156aede7bb125e76ccb4471f3b47dfd9454fdce29b30a4eaf2546e8a81a2d46d3fb2cf2652c5c15d2bf8e753f1b5c484c36fa55630ed067344711ae6da5dc11ee1b923786b4819ddd533047ef3d78f4a42df640ed905e7595a2452a1573276fe474b5b5341a2e0b74706afe7902916441a531586047428e40ec6a23715f2872f30e76962b23ddfd2392bc42e23ef35996b2353036736f68f2b6c311e97b4a577e5e78293ee7f8b53579671ad61da878945954ddb9b9e4f6dbed671f8cef2e6f47efabeac117d60ed28f34eaf9c52d28a7536da6b2f35dd4808a7eb6ead30cc96961681c388140b2a050c18e8ed118c55c4609625b8c08c55c5bb18e2fba3acff6b2479dc855be48e2e9d322bd19a89aab087959ddf8345ea65cb1f6c787dd433eaad7fa45cfd5d34131c3989078bd4958ff14e9d900da2a72fd6e56e7d83e246ef290ddabdf8a1cfb674155ead93c19f6ff96c6febd740084be07a1464ce6c07b08d263592c3489cd3687e0bb93306704c339fb01cfe561684ac49c8bfc01d3a8139c272aadd30000000049454e44ae426082", 8, 6),
    ];

    fn bytes(text: &str) -> Vec<u8> {
        (0..text.len())
            .step_by(2)
            .map(|at| u8::from_str_radix(&text[at..at + 2], 16).unwrap())
            .collect()
    }

    /// The pixel that Python drew at a place.
    fn pattern(x: usize, y: usize, depth: u32, kind: u8) -> [u8; 4] {
        let top = (1 << depth) - 1;
        let sample = |c: usize| (x * x * (c + 3) + y * 7 + c * 31 + x * y) & top;
        let byte = |c: usize| (sample(c) * 255 / top) as u8;
        match kind {
            0 => [byte(0), byte(0), byte(0), 255],
            2 => [byte(0), byte(1), byte(2), 255],
            3 => {
                let index = sample(0);
                let alpha = [0, 128].get(index).copied().unwrap_or(255);
                [
                    (index * 9) as u8,
                    (index * 5) as u8,
                    255 - index as u8,
                    alpha,
                ]
            }
            4 => [byte(0), byte(0), byte(0), byte(1)],
            _ => [byte(0), byte(1), byte(2), byte(3)],
        }
    }

    #[test]
    fn reads_the_patterns() {
        for (name, file, depth, kind) in PATTERNS {
            let made = read_png(&bytes(file)).unwrap_or_else(|error| panic!("{name}: {error}"));
            assert_eq!((made.width, made.height), (29, 15), "{name}");
            for (at, pixel) in made.rgba.chunks_exact(4).enumerate() {
                assert_eq!(
                    pixel,
                    pattern(at % 29, at / 29, *depth, *kind),
                    "{name} {at}"
                );
            }
        }
    }

    #[test]
    fn refuses_a_broken_file() {
        assert_eq!(read_png(b"no picture"), Err("not a PNG file"));
        let file = bytes(PATTERNS[0].1);
        for end in 0..file.len() - 4 {
            assert!(read_png(&file[..end]).is_err(), "cut at {end}");
        }
        // A changed byte must never panic. Some changes still give a picture.
        for at in 0..file.len() {
            for bit in 0..8 {
                let mut broken = file.clone();
                broken[at] ^= 1 << bit;
                let _ = read_png(&broken);
            }
        }
    }

    #[test]
    fn changes_the_colors_and_puts_our_pixels_on_top() {
        let picture = |rgba: &[[u8; 4]]| Picture {
            width: rgba.len(),
            height: 1,
            rgba: rgba.concat(),
        };
        let base = picture(&[
            [1, 2, 3, 255],
            [4, 5, 6, 255],
            [1, 2, 3, 255],
            [0; 4],
            [0; 4],
        ]);
        let own = picture(&[[0; 4], [0; 4], [7, 7, 7, 255], [0; 4], [8, 8, 8, 255]]);
        let colors = [([1, 2, 3], [9, 9, 9]), ([9, 9, 9], [1, 1, 1])];
        let whole = [piece("0 0 5 1 0 0").unwrap()];
        assert_eq!(
            recolor(&base, &whole, &colors, &own),
            Ok(picture(&[
                [9, 9, 9, 255],
                [4, 5, 6, 255],
                [7, 7, 7, 255],
                [0; 4],
                [8, 8, 8, 255]
            ]))
        );
        // Two pieces in another place. The clear pixel at the end of the second one changes nothing.
        let own = picture(&[[0; 4], [0; 4], [0; 4]]);
        let moved = ["0 0 2 1 1 0", "2 0 2 1 0 0"].map(|text| piece(text).unwrap());
        assert_eq!(
            recolor(&base, &moved, &colors, &own),
            Ok(picture(&[[9, 9, 9, 255], [9, 9, 9, 255], [4, 5, 6, 255]]))
        );
        assert!(recolor(&base, &whole, &colors, &own).is_err());
        assert!(recolor(&base, &[piece("4 0 2 1 0 0").unwrap()], &colors, &own).is_err());
    }

    #[test]
    fn reads_a_piece() {
        assert_eq!(
            piece("2 6 10 9 0 7"),
            Some(Piece {
                from: [2, 6],
                size: [10, 9],
                to: [0, 7]
            })
        );
        assert_eq!(piece("2 6 10 9 0"), None);
        assert_eq!(piece("2 6 10 9 0 -7"), None);
        assert_eq!(piece("2 6 10 9 0 99999999999"), None);
    }

    #[test]
    fn reads_a_color() {
        assert_eq!(color("41e67f"), Some([0x41, 0xe6, 0x7f]));
        assert_eq!(color("41e67"), None);
        assert_eq!(color("+1e67f"), None);
    }
}
