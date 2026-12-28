# Skills e Caixa Misteriosa

O candidato contratos.1 usa o mesmo JAR de servidor para Addons 0.8.22 com metadados de build diferentes, inclusive caixa.1, e Essentials compatível com ResearchCoverage (testados 1678 e 1690). O EasyVIP pode estar ausente. Não é necessário selecionar uma variante do Skills conforme a loja.

O servidor resolve a assinatura pública estática booleana de Missions.permanentInventoryAvailable(ServerPlayer) no início e consulta o estado a cada ação. Na ausência da API, o log identifica bigminecraftaddons e a progressão do jogador fica bloqueada. A proteção de spawn, a prontidão FTB, os recibos e a cobertura de atividades Pokémon continuam obrigatórios nos respectivos caminhos.

Confira o SHA-256 de cada artefato contra o manifesto de entrega antes da instalação, inclusive a variante de servidor do Addons. O Skill mantém o manifesto de campo e os cinco hashes de Dungeon, Fishing, Gyms, Leaderboards e Safari. Alterações nesses cinco ainda podem suspender a progressão.

## Validação

- Fabric com Java 21, marcador público e adaptador Cobblemon 1.8.4. FieldPackTest cobre a matriz de versões, ausência de EasyVIP e perda de provedor.
- tools/test-classic-protection.py exercita ClassicGate.start e eventos de dano, inventário temporário, retorno incompatível e perda de API obrigatória. tools/test-essentials-spawn.py cobre a proteção de spawn e FTB.
- Verificação offline do JAR remapeado com os cinco artefatos correspondentes e substituições negativas. Nenhuma alteração de configuração ou cliente.
