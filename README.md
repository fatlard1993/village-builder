# Village Builder

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/village-builder"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Villages grow on their own. Their Builder works out what the village is short of, gathers for it, and one dawn the house is standing. You can hurry it along; you are not what causes it.

![A freshly built plains house of cobblestone and oak on open grass, villagers gathered in front of it beside the Builder's Table](screenshots/new-house.jpg)

## How it works

Villages work out their own needs (housing, food, workshops, defenses) and choose what to build next. A plains village builds plains houses, a taiga village taiga ones: whatever the game's own villages are made of, and the bigger the building, the more it costs.

The Builder villager gathers materials autonomously each dawn. You can speed things up by trading materials or depositing them in the Builder's Table. When everything's ready, the structure appears at dawn. Villagers gather to look.

## What to know first

- **The Builder** is a villager profession with 5 trade levels. It buys building materials, sells structure plans from level 2 that let you nudge the village's direction, and sells a Builder's Flag at level 5 that says where the next building goes.
- **The Builder's Table** is its workstation: a shared village inventory where players can deposit building materials, showing the current construction plan, progress percentage, and material requirements. It spawns naturally in new villages and may appear in existing ones near bells.
- **Other mods of the suite** add their buildings to the list when installed: post offices, castles, a smokehouse, a schoolhouse, a railway station, a fishing pier, a boatwright's slip and a gold golem among them.
- Overworld only.

## Learn more

- [Features](docs/features.md): the Builder's trades, the Builder's Table, how construction goes, the seasonal surprises, the advancements and the limits.
- [With other mods](docs/other-mods.md): what each mod of the suite adds to a village's build list, what village-mail and village-quests add besides, and where to see each building pictured.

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
- With Village Castles installed, a village of 15 with two Builders and five finished buildings plans a castle next, whatever else it lacks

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
