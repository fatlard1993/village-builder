# Features

### The Builder
- New "Builder" villager profession with 5 trade levels
- Uses the Builder's Table as their workstation
- Buys building materials, a new tier at each level (stone, logs, planks, glass/wool/terracotta/bricks, metals/tools/leather); materials sold to a Builder go into the village's stock
- Pricing follows the current plan: materials it is short of fetch more, materials it has nearly enough of fetch less
- Sells structure plans from level 2 that let you nudge the village's direction
- Sells a Builder's Flag at level 5 (4 emeralds): right-click the ground within 64 blocks of a Builder's Table, or of anything its village has built, and the village's next building goes there. If it can't, you are told what is in the way and keep the flag
- Gathers materials autonomously each dawn (rate scales with number of builders)

### The Builder's Table
- Custom workstation block that is the village construction hub
- Opens a shared village inventory where players can deposit building materials
- With [Village Quests](https://github.com/fatlard1993/village-quests), taking something out costs as much standing as giving it earns. The table says so, and says roughly how much once you pick something up; put it back before you close the table and it costs nothing. Taking uses up the goodwill you have and never makes you an enemy: past that you owe the village, and what you give pays it off before it earns anything
- Breaking a village's only table drops its stores, and costs the same as taking them. If something else destroys the table, the village keeps its stores for the next one within 16 blocks
- Shows the current construction plan, progress percentage, and material requirements
- Crafted from a Crafting Table + Smithing Table + Stonecutter + Furnace (2x2)
- Spawns naturally in new villages and may appear in existing ones near bells. A town already building from a table is not given another, however far its own has moved. Everybody within 64 blocks of the table or of something the town has built belongs to it, so a Builder across town still works for it and what you sell them still arrives
- Moves next to each new building once it is built, and whoever works at it goes on working at it

### Gifts
- A village keeps whatever it is given. What its buildings are made of goes in the table's slots
- Anything else, and whatever there is no room for, is kept as its worth in materials and counts toward what the plan is short of. The table says how much is held
- A gift is worth what a villager would pay for it: a diamond is an emerald, and an emerald is 16 cobblestone, 8 logs, 4 iron or 2 gold. Something crafted is worth what went into it, less for wear and more for enchantments
- Held worth never turns into items to take out, and it is lost if you break the village's last Builder's Table

### Construction
- Plans auto-assigned on village discovery and after each completed build
- Players can buy alternative plans from Builder villagers to influence the direction. With [Village Quests](https://github.com/fatlard1993/village-quests), the village thinks better of whoever bought the plan once the building is up, on or not
- With [Village Castles](https://github.com/fatlard1993/village-castles), a grown village plans a castle next: once it has 15 villagers, two Builders and five finished buildings, the biggest it has the Builders and the room for (the Castle Seat takes three Builders). One a village, and none where the village came with one. If the ground turns out not to do, it builds something else before it tries again
- Materials tracked in a shared 27-slot inventory
- Construction triggers once, as dawn comes, when all materials are gathered and a Builder is present. What is finished gathering or given later in the morning waits for the next dawn; nothing goes up in the day
- The Builder looks over all the ground within 48 blocks of the table, and prefers a level spot near the middle with room round it. Slopes of a block or two are cut and filled to fit; ice, water, trees, farmland and anything built are left alone
- Natural ground looks the same whoever laid it, so a dirt terrace or a sand garden of yours can be built on. With [Kragle](https://github.com/fatlard1993/kragle), glue it: nothing glued is built on, dug up, filled in or paved over, nor is the air in a glued area
- The village only plans what it has room for. If a plan you chose has nowhere to go, you are told why and it is kept for three dawns while you make room
- Nobody is walled in: whoever is standing where a building goes up is stepped to the nearest clear spot beside or inside it
- A building goes up off the streets and clear of other doors, set into the ground as the game's own village houses are, facing the way that gives its door the shortest walk to a street
- A path is laid from its door to the nearest street, in whatever that street is made of: dirt path, or a desert village's smooth sandstone. Where there is no street, it goes to the Builder's Table. With [Snow Path](https://github.com/fatlard1993/snow-path) installed, a snowy village's are always snow path
- The Builder's Table then moves beside the new building, 8 to 15 blocks off, or up to 24 if there is no room nearer: always onto open ground that can be walked to from the street, never a roof or a cliff top. With no such ground it stays where it is
- Villagers gather to admire new buildings; nearby players receive chat announcements. Materials brought to the village are told only to whoever brought them, in a line above their hotbar

### Seasonal surprises

Villages celebrate the seasons with special structures that appear in the build pool at certain times of year. Keep an eye on your villages during the holidays.

### Advancements
On the shared village tab: **Breaking Ground** for placing a Builder's Table, then **It Takes a Village**, **Growing Community** and **Master Patron** for being within 64 blocks when a village finishes a building, its fifth, and its tenth.

### Limitations
- Overworld only. Builder's Tables placed in other dimensions will not function, with one exception: a [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) arena on overworld ground, where a village lasts only as long as the arena and nothing about it is saved.
