1. reset to f15f11e, start 10:18
3. wrote logic/src/dat.rs (inflate, NBT, level_is_hardcore, import_game_rules) with 10 tests, pass
4. bug 1 gate (logic::exile_applies, settings::is_hardcore) and bug 2 import (settings::load_world) wired
5. bug 3: logic eternal bundle weight fns, sdk totem.rs TotemTooltip, bundle.rs tooltip; lang keys exist in all files
6. gates: test-logic 354 ok, sdk unit 355 ok (-D warnings), package built + checked sha d2265879...
