# HML8 · recibos de campo do Cobblemon 1.8.4

O suporte continua opcional. O arquivo de configuração e as instruções de compilação da [HML7](COBBLEMON-HML7.md) continuam aplicáveis com `0.1.0-hml.8`. O modo padrão é `observe`. O modo `active` é restrito à montagem mínima e falha fechado com complementos de atividade. A HML8 não publica créditos no Essentials. Para a montagem com Cobblemon, forneça os dois JARs de compilação passados em `-PcobblemonJar` e `-PcobblemonKotlinJar`. A automação de build sem esses parâmetros continua verificando a montagem Fabric clássica.

| Trilha / efeito | Identidade e condição |
|---|---|
| Pesquisador | `scan/<jogador>/<pokemon>`. Entidade presente, comum, selvagem, sem disfarce, do `PlayerSpawner`; scanner nativo, alcance/linha de visão e Pokédex com a descoberta registrada. |
| Caçador | `capture/<pokemon>`. O impacto da bola do jogador precisa encontrar o mesmo objeto selvagem cuja origem a sessão observou. A conclusão nativa tem até 300 ticks para devolver o mesmo lançador, bola, Pokémon, UUID e espécie, fora de batalha. A equipe ou o PC do titular precisa conter o mesmo Pokémon. |
| Treinador | O observador acompanha os atores de um PvW de dois lados. A concessão experimental requer vitória nativa, contraparte selvagem natural nocauteada, Pokémon próprio participante, nível adversário de pelo menos 60% do parceiro de maior nível envolvido e golpe registrado para o lado jogador. `trainer-credit=false` é o padrão. XP da skill é separado do XP Pokémon. |
| Criador | Observação de eclosão. A comparação de IVs próprios é somente leitura. Prova de produção para ganho de XP pendente. |
| Pistas V2 | O atlas lista os próprios habitats confirmados. Pistas acionáveis por horário, clima e rota ainda não estão implementadas. |
| Acampamento, Pulso, reembolso, incubação, XP Pokémon extra | Sem implementação ativa. As flags `acampamento`, `pulso`, `reembolso`, `incubacao`, `bonus-xp` e `eclosao-xp` rejeitam configuração `true` com diagnóstico. |

A origem do encontro é intencionalmente efêmera. Reinício, entidade descarregada ou troca de objeto não preservam prova de origem. Os recibos já gravados sobrevivem no SQLite. Prova de armazenamento da captura é do objeto em memória no caminho nativo de entrega. Cobblemon e Skills salvam em sistemas separados. Uma queda entre os dois commits não oferece atomicidade entre mods. Por isso, não se usa esse caminho para chaves ou reembolso.

## Evidência do laboratório

O cliente escaneou e capturou um Bidoof gerado pelo spawner do jogador. Os recibos do mesmo UUID mantiveram 18 XP de pesquisa e 12 XP de captura após a parada e a reabertura da SQLite. Uma vitória nativa de Machop nível 5 contra Bidoof natural nível 3 gravou um recibo de Treinador de 10 XP com a flag experimental habilitada. O ambiente de teste ajustou o peso do spawn por datapack e estabilizou o alvo para automatizar a entrada em tela virtual. Os comandos de preparação não criaram os alvos dos testes positivos. O estado protegido foi testado como veto da montagem, não como visita real a cada instância.

Seis testes focalizados passaram, incluindo a repetição concorrente, a unicidade por presa, o rollback injetado e os limites diário e total. O build do adaptador foi testado sem Cobblemon, com Cobblemon em ambiente mínimo e com complementos. Sem êxito integral de eclosão E2E, o Criador fica em observação.

## Limite de integração do Cobbreeding 2.4.1

O ponto de emissão tem de ser a produção em `PokemonPastureBlockEntityMixin.cobbreeding$addEgg`, antes da inserção nativa no pasto. `EggUtilities.getEggFromPokemonProperties` também pode atender outros fluxos e sozinho não comprova criação legítima. Registrar a origem com serial opaco novo, titular e pai/mãe reais antes da entrega. O item pode transportar apenas o serial. A autoridade continua em registro do servidor, que conserva emitido, reservado e consumido. Copiar o item não cria outro direito.

O ponto de confirmação é a combinação da inserção real do filhote com a conclusão do decremento em `PokemonEgg.inventoryTick`. A versão examinada publica `HATCH_EGG_POST` dentro de `hatchEgg`, antes de `ItemStack.shrink(1)` no chamador, e ignora o booleano de `PlayerPartyStore.add`. O POST não transporta item, serial ou resultado de armazenamento. Um patch no produtor precisa devolver explicitamente uma confirmação de eclosão e associá-la ao serial antes de expor um callback consumível pelo Skills. Também precisa reconciliar armazenamento e consumo se houver interrupção entre os dois. O caminho por comando permanece sem serial. A incubação exige prova da unidade do timer, titularidade, cota e mutação única sobre o mesmo serial.

Critérios no laboratório do produtor: dois ovos legítimos idênticos devem ter IDs distintos, uma cópia/replay do mesmo ID só admite uma conclusão, falha de inserção ou transição incompleta não credita, desconexão e reinício conservam a decisão. Só depois validar eclosão iniciada no pasto em dois clientes. A HML8 não redistribui nem modifica o JAR de terceiro.

## Demais vetos práticos

- Recuperação precisa observar débito e conclusão negativa definitiva, inclusive devoluções nativas. `CaptureContext` informa cálculo, e `breakFree` é privado.
- Pulso precisa provar ordem/composição da taxa nos complementos e a preservação de vetos. O listener atual de impacto não altera chance.
- Acampamento precisa de autorização pós-batalha revalidada enquanto o jogador descansa e preservação do pipeline de cura.
- Bônus de XP Pokémon continua bloqueado. O evento `EXPERIENCE_GAINED_EVENT_PRE` não fornece `battleId` e a comparação de margem depende da ordem do cap do RCT.
- Nenhuma execução ativa em Safari, Gym, Dungeon, Raid, Torre, PvP ou competitivo. O veto nesta revisão é da montagem, ainda sem consulta de área ou fila.
