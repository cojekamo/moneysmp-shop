# MoneySMPShop

Config-driven Paper 26.2 shop plugin source.

## Build
- Java 25
- Gradle 9.2.1
- Paper API 26.2
- VaultAPI 1.7 (compile-only); install Vault and a Vault-compatible economy provider on the server.

The complete Gradle project is in [MoneySMPShop-source.zip](./MoneySMPShop-source.zip). Extract it, enter `moneysmp-shop-v2/`, then run:

```bash
gradle --no-daemon clean build
```

The GitHub Actions workflow builds the source on every push and uploads the plugin JAR as a workflow artifact.

## Important
The included catalogue is a starter catalogue based on the shop items confirmed in the design conversation. It is not a full import of the previous shop's complete item database. Review and expand `src/main/resources/config.yml` before production use.
