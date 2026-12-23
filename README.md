# MoneySMP Plugins

Both plugins target **Paper 26.2** and are compiled with **Java 25**.

## MoneySMPShop 1.1.2
- Vault economy integration; install Vault and a Vault-compatible economy provider.
- All shop categories, products, prices, slots, names, descriptions and menu text are configurable in `src/main/resources/config.yml`.
- Product prices are validated against the configured minimum (at least $100).
- Configurable purchase cooldown.
- Configurable overfill. Items that do not fit are dropped beside the player.
- World-specific overfill and cooldown overrides. The supplied config disables overfill in the `spawn` world and enables it in the Donut dimensions.
- Admin permission: `moneysmp.shop.admin`.

## MoneySMPAuth 1.0.0
- Requires AuthMeReloaded with its API v3.
- AuthMe remains responsible for passwords, registration, login and access restrictions.
- Displays `/register [password] [password]` for unregistered players and `/login [password]` for registered, unauthenticated players.
- The prompt is displayed as a centred title and disappears when AuthMe reports the player authenticated.
- Text and refresh timing are configurable in `auth/src/main/resources/config.yml`.

## Build
- Java 25
- Gradle 9.2.1
- Paper API 26.2
- VaultAPI 1.7 (compile-only for MoneySMPShop)
- AuthMe API v3 is accessed reflectively; AuthMeReloaded must be installed on the server.

The GitHub Actions workflow builds both JARs and uploads them together as the `MoneySMP-Plugins` artifact.
