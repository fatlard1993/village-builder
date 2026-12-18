# Village Builder

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/village-builder"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Villages grow on their own. Their Builder works out what the village is short of, gathers for it, and one dawn the house is standing. You can hurry it along; you are not what causes it.

![A freshly built plains house of cobblestone and oak on open grass, villagers gathered in front of it beside the Builder's Table](screenshots/new-house.jpg)

## How it works

Villages work out their own needs (housing, food, workshops, defenses) and choose what to build next. A plains village builds plains houses, a taiga village taiga ones: whatever the game's own villages are made of, and the bigger the building, the more it costs.

The Builder villager gathers materials autonomously each dawn. You can speed things up by trading materials or depositing them in the Builder's Table. When everything's ready, the structure appears at dawn. Villagers gather to look.

## Features

### The Builder
- New "Builder" villager profession with 5 trade levels
- Uses the Builder's Table as their workstation
- Buys building materials, a new tier at each level (stone, logs, planks, glass/wool/terracotta/bricks, metals/tools/leather); materials sold to a Builder go into the village's stock
- Pricing follows the current plan: materials it is short of fetch more, materials it has nearly enough of fetch less
- Sells structure plans from level 2 that let you nudge the village's direction
- Sells a Builder's Flag at level 5 (4 emeralds): right-click the ground within 64 blocks of a Builder's Table and the village's next building goes there, if the spot is clear
- Gathers materials autonomously each dawn (rate scales with number of builders)

### The Builder's Table
- Custom workstation block that is the village construction hub
- Opens a shared village inventory where players can deposit building materials
- Shows the current construction plan, progress percentage, and material requirements
- Crafted from a Crafting Table + Smithing Table + Stonecutter + Furnace (2x2)
- Spawns naturally in new villages and may appear in existing ones near bells
- Moves next to each new building once it is built

### Construction
- Plans auto-assigned on village discovery and after each completed build
- Players can buy alternative plans from Builder villagers to influence the direction
- Materials tracked in a shared 27-slot inventory: what you see is what the village has
- Construction triggers at dawn when all materials are gathered and a Builder is present
- Villagers gather to admire new buildings; nearby players receive chat announcements

### Seasonal surprises

Villages celebrate the seasons with special structures that appear in the build pool at certain times of year. Keep an eye on your villages during the holidays.

### With other mods
- **[village-mail](https://github.com/fatlard1993/village-mail)**: its post offices and public mailbox join the build list. Builders send construction updates and milestone letters to players with mailboxes nearby.
- **[village-quests](https://github.com/fatlard1993/village-quests)**: taking items out of the Builder's Table costs reputation. Build announcements include village names. Three custom quest types: fetch materials, survey a build site (rewarded with a Builder's Flag), rush supplies.
- **[village-castles](https://github.com/fatlard1993/village-castles)** and **[poopsmith](https://github.com/fatlard1993/poopsmith)**: add their buildings to the list when installed (the Watch Keep, Walled Fort and Castle Seat, at most one per village; a latrine). With village-quests, a castle's chests count as the village's.
- **[lets-cook](https://github.com/fatlard1993/lets-cook)**, **[learning-blocks](https://github.com/fatlard1993/learning-blocks)**, **[minecart-mania](https://github.com/fatlard1993/minecart-mania)** and **[minedew-fishing](https://github.com/fatlard1993/minedew-fishing)**: add a building each, at most one per village: a smokehouse with the butcher's smoker; a schoolhouse whose class register leads into the classroom; a railway station with a stretch of line and the mason's stonecutter; and, for a village by the water only, a fishing pier run out from its shore, with the fisherman's barrel.
- **[big-boats](https://github.com/fatlard1993/big-boats)**: for a village by the water only, at most one, a boatwright's slip run out from its shore, with a workbench and timber, and a little sailing boat moored alongside: whoever takes her helm first sails her away and keeps her.

### Advancements
On the shared village tab: **Breaking Ground** for placing a Builder's Table, then **It Takes a Village**, **Growing Community** and **Master Patron** for being within 64 blocks when a village finishes a building, its fifth, and its tenth.

### Limitations
- Overworld only. Builder's Tables placed in other dimensions will not function, with one exception: a [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) arena on overworld ground, where a village lasts only as long as the arena and nothing about it is saved.

## For server owners

### How a village chooses

No hardcoded list of buildings: whatever the game's village pools hold (a datapack that changes them included) is what Builders can build.

- Reads the `village/<biome>/houses` template pools at server startup for 5 biomes (plains, taiga, desert, savanna, snowy), and analyzes every building they hold
- Derives material requirements from actual block composition; bigger buildings cost more
- Classifies structures by need: beds = housing, crops = food, workstations = profession, walls = defense
- Other mods can register structures into the pool via the API; they compete on equal footing. A mod's building can also choose its own site, such as a pier at the water's edge, and is then offered only to villages that have somewhere for it

- Scans village conditions: housing, food supply, farmland, profession diversity, defenses
- Six-tier priority system: Housing > Food > Profession > Defense > Utility > Prosperity
- Automatically selects construction plans based on what the village lacks most

### Server commands

All require operator permission (level 2):
- `/villagebuilder status`: view the nearest village's plan, progress, and materials
- `/villagebuilder list`: count of all tracked villages
- `/villagebuilder reassign`: force plan reassignment for the nearest village
- `/villagebuilder testplan`: place a small test building at your position through the procedural build path (a debugging aid)

### Pandorical

Village Builder goes on the server only, with [Fabric API](https://modrinth.com/mod/fabric-api) beside it, and **[Pandorical](https://github.com/fatlard1993/pandorical) is required there and on every player's client**: the Builder's Table and the Builder's Flag are new to the game, and a client without Pandorical has no entry for them.

### Development

Installing, building and the API for other mods are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
