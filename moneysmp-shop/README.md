# MoneySMPShop (Paper 26.2)

Java 21 Paper plugin project. Uses Vault economy when available.

## Build

Install Gradle 8.14+ and run:

```bash
gradle build
```

The plugin JAR will be in `build/libs/`.

## Install

1. Install Vault and your existing economy provider.
2. Put `MoneySMPShop-1.0.0.jar` in `plugins/`.
3. Start Paper once; edit `plugins/MoneySMPShop/config.yml`.
4. Use `/shop`.

## Screenshot fidelity notes

The two supplied screenshots only reveal the main menu's visible category positions and part of the Building Blocks grid. The config preserves those visible positions. Unseen product names, prices, later-page contents and page-button positions are deliberately not invented. Set pagination slots after providing a screenshot that shows them.

The dark slot appearance in the screenshot is a client-side inventory texture. Stained-glass panes are used as the requested fill items in empty menu slots; reproducing a custom GUI texture exactly requires the matching client resource pack as well.

## Important initial data status

Only the visible `POLISHED DIORITE` price ($500) is confirmed by the screenshot. Other products are placeholders with price `0` and must be completed before opening the shop to players. Remove placeholder entries or set their real prices in config.
