# MoneySMPShop

Config-driven Paper 26.2 shop plugin.

## Build
- Java 25
- Gradle 9.2.1
- Paper API 26.2
- VaultAPI 1.7 (compile-only). Install Vault and a Vault-compatible economy provider on the server.

The Java source is stored in `MoneySMPShop.java.gz`. The GitHub Actions workflow restores it, compiles the project, and uploads `MoneySMPShop-1.1.1.jar` as a workflow artifact on every push.

To build locally, decompress the source into `src/main/java/net/moneysmp/shop/MoneySMPShop.java`, then run:

```bash
gradle --no-daemon clean build
```

## Important
The included catalogue is a starter catalogue based only on the items confirmed in the design conversation. It is not a full import of the previous shop's complete item database. Review and expand `src/main/resources/config.yml` before production use.
