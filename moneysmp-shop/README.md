# MoneySMPShop (Paper 26.2)

## Build
Needs JDK 25 and Gradle 9.1+: `gradle build`. The jar is in `build/libs/`.

## Install
1. Install Vault and an economy plugin.
2. Put the jar in `plugins/`.
3. **Delete an old `plugins/MoneySMPShop/config.yml`**, or the old layout stays.
4. Restart, set prices in the config, then use `/shop`.

## Editing items
In `config.yml`, each category lists `MATERIAL: price`. Order is menu order; 14 per page.

Item lists outside Building Blocks, category names and button positions are chosen defaults, not copied from the screenshots.

## Buying
Clicking an item opens it in the middle, red remove panes on the left, green add panes on the right, then Cancel and Buy. Worlds listed under `buying.no-drop-worlds`
never drop overflow items; put your spawn world's exact folder name there.
