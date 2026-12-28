# Compatibilidade do Skills no BigMonCraft

A partir de contratos.2, o servidor consulta o Fabric Loader pelos provedores usados. Não compara inventário global, origem ou SHA de mods durante o jogo. EasyVIP e a variante da loja são independentes. Uma atualização de metadados do Addons, inclusive caixa.1, dispensa recompilar Skills.

- A integridade pertence à entrega. Verificar SHA-256 dos artefatos contra o manifesto antes da instalação, guardar cópia do JAR anterior e conferir o hash instalado antes de reiniciar. Usar o JAR de servidor.
- ClassicGate mantém os provedores obrigatórios configurados, a região de spawn, prontidão FTB e os vetos ao vivo. A API pública estática booleana Missions.permanentInventoryAvailable(ServerPlayer) protege o XP do jogador. A ausência da API de licença do Porto bloqueia habilidades de construção no mundo principal.
- ResearchCoverage define mínimos para adaptadores de atividade. A versão carregada precisa corresponder à inicializada nesta sessão. O adaptador Cobblemon segue específico de 1.8.4. O campo Pokémon exige as proteções inicializadas e consulta sessões de eventos, torre e batalha antes de autorizar ações. Falha de contexto impede a progressão dependente.
- Conferir no boot a versão interna, banco, FTB, activeContext=true e ausência de avisos de integração. Para reverter, parar com salvamento e restaurar o JAR anterior verificado.

## Validação

FieldPackTest e ResearchCoverageTest cobrem independência da loja, metadados e perda de cobertura. tools/test-classic-protection.py exercita ClassicGate.start, eventos de dano, inventário temporário e assinatura incompatível. tools/test-essentials-spawn.py e tools/test-production-activity.py cobrem FTB, perímetros e atividades. tools/gametest.sh usa uma instância descartável.
