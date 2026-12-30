# BigBangSkills

Server-side Fabric/NeoForge skill progression for Minecraft 1.21.1, implemented independently with mcMMO used only as a fixed behavioral reference.

[Painel e comandos de classificação, poder e recargas](docs/MENU-SKILLS.md#comandos-de-consulta)

## Candidato Retro · 27/12/2026

[Candidato Retro 3 e decisão de homologação](docs/audits/2026-12-27/fases-2-8/RETRO-3.md) · [Resultados, pendências e retorno das fases 2 a 8](docs/audits/2026-12-27/fases-2-8/README.md) · [Sistema de XP e prévia offline](docs/XP_SYSTEM.md) · [81 habilidades](docs/audits/2026-12-27/fases-2-8/habilidades-retro.csv)

O saldo em XP permanece. O nível inicial passa a 0, Golpes Serrilhados exige 50 e a progressão continua após 1.000. Antes de trocar um servidor existente, confira a curva, os limites locais, os benefícios a recuperar e a exportação das recargas. O candidato está em homologação local.

## BigMonCraft HML6

[Progressão, configuração e matrizes](docs/hml6/README.md) · [Contrato experimental de chaves físicas, desativado](docs/hml6/KEYS.md)

## Development

- Branch publicada: `master`
- Baseline: [mcMMO parity baseline](docs/reference/MCMO_PARITY_BASELINE.md)
- Skill matrix: [MCMO_SKILL_PARITY.md](docs/reference/MCMO_SKILL_PARITY.md)
- [Skills Pokémon de campo, configuração e homologação](docs/pokemon/README.md)
- Configuration mapping: [MCMO_CONFIG_MAPPING.md](docs/reference/MCMO_CONFIG_MAPPING.md)
- Known differences: [MCMO_KNOWN_DIFFERENCES.md](docs/reference/MCMO_KNOWN_DIFFERENCES.md)
- [Auditoria de mensagens, XP, Ruínas e GameTests de 27/12/2026](docs/audits/2026-12-27/README.md)
- [Fase 1 e primeira otimização do índice de blocos](docs/audits/2026-12-27/fase-1/README.md)
- Historical audit: [FULL_SKILL_PARITY_AUDIT.md](docs/audits/FULL_SKILL_PARITY_AUDIT.md)

Every feature change should be committed in a small thematic commit, preferably one module or skill at a time. XP values, difficulty, cooldowns, unlocks and restrictions must remain traceable to the fixed mcMMO baseline or be documented as an explicit incompatibility.

Use Java 21 and `./gradlew --no-daemon build` for the normal build. For isolated local Minecraft tests run `tools/gametest.sh` on Fabric and `tools/gametest.sh neoforge` on NeoForge. Both commands use the local Codex Minecraft launcher and keep logs and an XML report in the loader build directory. The server scenarios include a test-only spear mapping. They do not load a complete BigMonCraft pack.
