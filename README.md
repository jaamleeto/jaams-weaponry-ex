# Jaam's Weaponry: Extended

Jaam's Weaponry: Extended serves as an official expansion framework for Jaam's Weaponry, allowing you to easily create custom weapons and weapon tiers using simple config files. By automatically generating complete weapon sets and giving you full control over properties, crafting recipes, tooltips, tags, and combat mechanics, it gives you all the tools needed to completely customize your modpack's gear progression.

## Content

- **Custom Tiers & Weapons** — Config-driven framework to define custom material tiers, auto-generate full weapon sets, and build standalone unique weapons with customized properties, recipes, tooltips, tags, and mechanics

## Requirements

- Minecraft 1.20.1
- Forge 47.x
- Jaam's Weaponry
- Java 17

## Handle colour and your own textures

The single weapons (nunchaku, giant shuriken, bokken, the bows and crossbows, the broom...) and the slingshot use the original mod's textures split
into layers: `base_<weapon>_0` the material (grey, takes the tier's colour), `_1` the handle (grey too; takes the
handle colour, or by default the colour in `assets/jaams_weaponry_ex/base_handle_colors.json` that gives back the
original wood) and `_2` what is never tinted (chains, bow strings, arrows, stakes, fireworks, the whip's leather, the gold
of the royal weapons). The 3D in-hand models (broom, flint hammer) draw each piece once per layer. A palette applies to every
picture of a weapon (a bow pulled, a crossbow loaded); a mask only to the icon. The mask editor starts with those pixels as "decoration" and can move them to another layer.

Every weapon has two layers: the material (layer 0, tinted with `properties.color`) and the handle (layer 1).

- `properties.handle_color` tints the handle of every weapon of the file (the default handle is turned into grey shades first, so the colour shows evenly). Leave it out to keep the handles as drawn.
- `textures.weapons` changes the look per weapon (`"*"` is every weapon; a weapon's own entry goes on top of it):

```json
"textures": {
    "weapons": {
        "*":          { "handle_color": "#2B1D14" },
        "katana":     { "icon": "custom:frost_katana" },
        "greatsword": { "material": "custom:ember_blade", "handle_color": "#2B2B2B" }
    },
    "heavy_material": "custom:heavy_amethyst",
    "double_material": "custom:double_amethyst"
}
```

A weapon entry takes `color`, `handle_color`, `material`, `handle`, `icon` (the whole inventory icon), `handheld_material`, `handheld_handle`, `handheld` (the big 32 x 32 in-hand model of the weapons that have one), `tint_material` and `tint_handle` (by default the default textures are tinted and your own are drawn as they are).

A texture is `custom:<name>`, a PNG of `config/jaams/weaponry_ex/textures` (subfolders allowed, `.mcmeta` animations kept), or the id of a texture of any mod or resource pack under `textures/item` or `textures/block` (`mymod:item/frost_katana`). Everything can be set in the Textures section of the Tier Editor and the Weapon Editor, which preview it live.

## Numbers per weapon, attributes and more triggers

- `weapon_stats` gives single weapons numbers of their own (`"*"` for every weapon): `attack_damage` and `attack_speed` (the numbers the tooltip shows), `durability`, `enchantability`, `dyeable` and `attributes`.
- `attributes` (every weapon) and `weapon_stats.<weapon>.attributes` add attribute modifiers while the weapon is held: `{ "attribute": "forge:entity_reach", "amount": 0.5, "operation": "addition", "slot": "mainhand" }` (`operation`: `addition`, `multiply_base`, `multiply_total`; `slot`: `mainhand`, `offhand`).
- `on_kill` takes the same effects as `on_hit`, and each effect of `on_hit` can be `critical_only` (the older `on_crit` still works); `while_held` is a list of effects the holder has while holding the weapon (`effect`, `amplifier`, `slot`: `mainhand`/`offhand`/`either`, `particles`, `icon`).
- `spawn`: mobs that may spawn holding a weapon of the tier (`entities` with ids or `#tags`, `chance`, `weapons`, `drop_chance`). `loot`: loot tables the weapons are added to (`tables`, `chance`, `weapons`, `damage_min`/`damage_max` for worn weapons).

## Look and dyeing

`properties` also takes `glint` (`default`, `always`, `never`), `emissive` (`none`, `material`, `handle`, `both`: those layers glow in the dark), `trail_color` (the Epic Fight trail), `dyeable` (true by default) and `dye_layer` (`material` or `handle`: what a dye colours). Weapons are dyed at a crafting table with dyes, as the gauntlets of Jaam's Weaponry; the mod's dye recipe takes the place of the base mod's one so that `"dyeable": false` is respected (the base mod's items are dyed as before).

## Palettes, masks and the name

- `properties.palette` (and `textures.weapons.<weapon>.palette`): two to six colours from the darkest to the lightest; each shade of the default material texture takes the colour at its place, as armour trims do, in place of the plain `color`. `handle_palette` does the same for the handle. The editor has ready palettes and takes one from any item's texture.
- `textures.weapons.<weapon>.mask` and `handheld_mask`: which pixel of the default textures is `m` material, `h` handle, `d` decoration (drawn as it is, never tinted) or `.` removed, a row of characters per row of pixels. The editor's **Edit mask...** paints them on the weapon.
- `properties.name_color` and `name_style` (`bold`, `italic`, `underline`...): the colour and style of the name, in place of the rarity's colour. The rarity is now read while the game runs too.

## Right click, sounds and particles

- `on_use`: what a right click does, then a cooldown (`ability`: `dash`, `leap`, `projectile`, `shockwave`, `heal`, `effect`; `cooldown` in ticks, `power`, `damage`, `radius`, `projectile`, `effect`/`amplifier`/`duration`, `heal`, `durability_cost`, `sneak` to keep the weapon's own right click while standing, `sound`, `particle`). A shockwave also applies the weapon's `on_hit` effects to every mob it reaches.
- `fx`: `hit_sound`, `crit_sound`, `kill_sound`, `equip_sound` (`{ "sound": "...", "volume": 1, "pitch": 1, "pitch_variation": 0.1 }`) and `held_particle` (`particle`, `rate` per tick, `spread`), drawn around the hand of every player holding the weapon.

## Upgrades from your own tiers

`tier.base_tier` names a tier of Jaam's Weaponry (`diamond`) or one of the definitions of this mod (`ex:frost`, `jaams_weaponry_ex:frost`, or `frost` when the base mod has no tier of that name): with `"recipe_type": "smithing"` the weapons are upgraded from that tier's weapons, so tiers can be chained.

## Jaam's Weaponry's own tiers

The mod ships a definition for each tier of Jaam's Weaponry (wooden, stone, iron, golden, diamond, netherite, copper, rosegold, electrum, enderium, shinerite) with `"base_mod": true` and its exact numbers (per weapon where the base mod has its own). The base mod (and each addon below) no longer registers the weapons of those tiers: this mod registers its own items under the same ids, so worlds, recipes, tags, the original textures and models, the mod's data (Epic Fight capabilities...) and its code that uses those ids keep working, and the items read the definition like any other tier: numbers, attributes, effects, right click, sounds, names, recipes, loot and spawns are editable in the Tier Editor.

- `properties.original_look` (on by default) keeps the base mod's textures; off, the weapons take this mod's look (colour, palette, masks, textures of your own).
- Weapons added to a base tier (in the preview, right click) are new items in its namespace (`jaams_weaponry:diamond_pistol`).
- Weapons left out: with `tier.left_out` `"hide"` (the default) they still exist, for the worlds that have them, but lose their recipes and leave the creative tab, JEI and the suggestions of `/give`; with `"remove"` they are not registered at all (worlds lose them; the base mod's tags that list them skip them instead of failing).
- The tiers of two addons can be edited the same way, when they are installed: Silver and Necromium of *Jaam's Weaponry: Caverns and Chasms Addon* (`jaams_weaponry_cc`), and Dark Metal, Forgotten Steel and Vintage Alloy of *Jaam's Weaponry: Moongose Addon* (`jaams_weaponry_ma`). Their files say which mod they are from with `"base_namespace"`, and `"base_prefix"` when the weapons are named differently from the id (`"vintage"` for `jaams_weaponry_ma:vintage_katana`). A tier of an addon that is not installed is not loaded, and one whose material mod is missing (each file lists it in `conditions`) is skipped.
- The takeover needs this mod's mixins: the jar names them in its manifest (`MixinConfigs`, set in `build.gradle`; Forge 1.20.1 does not read `[[mixins]]` from `mods.toml`). Without them the original mods keep their weapons and the editor says so.
- Whether a tier exists is up to its file: `conditions` (mods that must be installed, or must not be with `"required": false`, and `any_mods`, a list of which one is enough) and `enabled`. `base_requires` tells which mods the original mod waits for. A tier with no required mods (or whose conditions hold) is always there: when the original mod left it out, this mod registers it anyway, with its materials and the original mod's recipes of it. Every tier ships with the conditions of the original mod (Copper needs Copper Age Backport); take that condition out in the editor and Copper is there without it, or add more mods it needs. When they do not hold, or with `enabled: false`, the tier is turned off: its weapons and materials are hidden (`tier.left_out` `"hide"`) or not registered at all (`"remove"`). A copy in the config folder that turns a tier off keeps the shipped file from loading in its place. Changes need a restart.
- With `properties.original_look` on (the default), the weapons the original mod had keep its models and textures (and Shinerite its dye colouring) in the game and in every editor and preview; only weapons added to the tier, or the tier with it off, use this mod's look.
- Every weapon of a tier is made this way, guns included. The few with a class of their own (the Netherite and Enderium shotguns, and the Necromium and Dark Metal ones of the addons) only added a melee attack that wears them when they hit: their files give them that attack damage and speed, and a gun with an attack damage of its own loses durability on each hit as those did. The heavier weapons are repaired with the tier's double or heavy material, as in the original mods.
- "Reset" in the editor goes back to the shipped definition; deleting the override does too.

## The creative tab

The **Tab Editor** (Tools) shows Jaam's Weaponry's creative tab as the game builds it, nine items a row with a line every five rows (one screen of the creative inventory). Drag an item, or pick it and click where it goes; the arrow keys, Home and End move the picked item, the search marks items. Saved, the order is kept in `config/jaams/weaponry_ex/tab_layout.json` and the tab shows it at once; items it does not name (added later) stay after the item they followed. **Default order** removes it. Weapons added to a tier go where the weapon before them is in the tab's order, so one put in place of another takes its place.

## Recipes of single weapons

`weapon_recipes.<weapon>` gives one weapon a recipe of its own in place of the file's: `"type": "shaped"` or `"shapeless"` with a 3 x 3 `grid` (items, `#tags`, `""` for empty, and `@raw`, `@double`, `@heavy` for the tier's material and its two material items) and a `count`; `"smithing"` with `template`, `base` and `addition`; or `"none"` for no recipe. The editor's Recipe section has the grid to fill (click a slot to pick, right click to empty) and shows the result.

## More weapons for single weapon files

The Weapon Editor can make single weapons of every other weapon of Jaam's Weaponry: rustic whip, nunchaku, bokken, tessen, royal sword, spear, rapier and axe, giant shuriken, pronged kunai, hunter's boomerang, war pick, flint hammer and mallet, sharp stone blade, the short, flat, compound, hunter's and royal bows and the hunter's, royal, great and stake crossbows. Each is the base mod's own item (its behaviour, animations and model) with the file's colour, numbers, effects and look; their grey textures are made from the base mod's. They have no recipe until one is given in Recipe.

## Editor helpers

- **+ New** starts empty, **from an item** (name, colour, recipe, repair item and numbers taken from the material: the numbers of the tier of the game or of a mod whose tools repair with it) or from a **template** (**Template** in the footer keeps the file in `config/jaams/weaponry_ex/templates`).
- The button beside **+ New** edits many files at once: colour, palette, durability ×, damage +, rarity, glint...
- **Fit to...** under the balance puts the tier's damage bonus, durability and enchantability between two tiers, equal to one, or a tenth past the strongest.
- The Text section gives each weapon names of its own in every language (pick the weapon in the preview), and adds languages from the game's list.
- The Text section also writes tooltip lines for the whole tier or for one weapon (added or replacing the tier's), in every language, with a colour and `&` codes.
- The recipe preview shows the recipe the world really has (datapacks and KubeJS included) while the file is unchanged. A tag is drawn as its items one after the other with a small tag in the corner; an item of a mod that is not installed as a barrier.
- The search above the form lists the options of every section whose name has the text.
- Right click an option to put back its original value; on the mod's own files a gold mark shows what differs from the shipped file.
- Keys: Ctrl+S saves, Ctrl+Z / Ctrl+Y (or Ctrl+Shift+Z) undo and redo, Ctrl+F searches, Tab goes to the next field.

## Commands and servers

`/jaams weaponry ex list | info <tier>` for everyone; `reload`, `validate [tier]`, `give <players> <tier> <weapon> [count]` and `export <tier>` for operators. `reload` reads the files again and applies what needs no restart, rebuilding recipes, tags and loot.

When a player joins a server the tiers are compared: a tier missing on one side or made of other weapons disconnects the player with the list of what differs. When only values differ, the player's game uses the server's for everything that needs no restart (looks, names, tooltips, effects, weapon stats, recipes) while connected, says so in the chat, and lists what still needs the same files and a restart; its own values come back when it leaves. After `reload` the server sends its new values to every connected player. While on another game's server, **Apply now** waits until the player leaves.

## Applying without a restart

Only what makes the items needs a restart: a new file, which weapons exist, `enabled`, the tier's durability, mining speed, damage bonus, harvest level, fire resistance, repair item, `weapon_stats.*.durability`, the creative tab and the smithing table. Everything else is applied from the editors with **Apply now** (effects, attributes, weapon damage and speed, colours and textures, recipes, tags and loot; the data part in singleplayer).

## Sharing

**Export** in the editors writes `config/jaams/weaponry_ex/exports/<id>.zip` with the file and its `custom:` textures, laid out like the config folder (unzip it into `config/` to install it). Dropping a zip or a JSON file on an editor imports it.
