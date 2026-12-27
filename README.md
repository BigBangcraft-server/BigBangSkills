# BigBangSkills

Server-side Fabric/NeoForge skill progression for Minecraft 1.21.1, implemented independently with mcMMO used only as a fixed behavioral reference.

[Painel e comandos de classificação, poder e recargas](docs/MENU-SKILLS.md#comandos-de-consulta)

## BigMonCraft HML6

[Progressão, configuração e matrizes](docs/hml6/README.md) · [Contrato experimental de chaves físicas, desativado](docs/hml6/KEYS.md)

## Development

- Branch publicada: `master`
- Baseline: [mcMMO parity baseline](docs/reference/MCMO_PARITY_BASELINE.md)
- Skill matrix: [MCMO_SKILL_PARITY.md](docs/reference/MCMO_SKILL_PARITY.md)
- Configuration mapping: [MCMO_CONFIG_MAPPING.md](docs/reference/MCMO_CONFIG_MAPPING.md)
- Known differences: [MCMO_KNOWN_DIFFERENCES.md](docs/reference/MCMO_KNOWN_DIFFERENCES.md)
- [Auditoria de mensagens, XP, Ruínas e GameTests de 27/12/2026](docs/audits/2026-12-27/README.md)
- Historical audit: [FULL_SKILL_PARITY_AUDIT.md](docs/audits/FULL_SKILL_PARITY_AUDIT.md)

Every feature change should be committed in a small thematic commit, preferably one module or skill at a time. XP values, difficulty, cooldowns, unlocks and restrictions must remain traceable to the fixed mcMMO baseline or be documented as an explicit incompatibility.

Use Java 21 and `./gradlew --no-daemon build` for the normal build. For isolated local Minecraft tests run `tools/gametest.sh` on Fabric and `tools/gametest.sh neoforge` on NeoForge. Both commands use the local Codex Minecraft launcher and keep logs and an XML report in the loader build directory. The server scenarios include a test-only spear mapping. They do not load a complete BigMonCraft pack.
