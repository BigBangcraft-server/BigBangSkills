# HML10 · Contexto protegido Cobblemon

A expansão continua opcional no Fabric. O diagnóstico `/skillsadmin pokemon contexto <jogador>` usa as autoridades instaladas, com acesso de operador. A consulta é server-side e somente leitura. Ela diferencia proteção confirmada (`PROTECTED`) de cobertura incompleta (`UNKNOWN`). As duas recusam os efeitos. `CAMPO` identifica o contexto básico de campo no stack mínimo. Flags e pré-requisitos de cada habilidade continuam valendo.

Versão inesperada, método indisponível, exceção, complemento desconhecido e sessão não válida mantêm o veto. Mesmo que uma das consultas falhe, outra confirmação de proteção é exibida. O efeito consulta o contexto na execução, incluindo as revalidações do Pulso e do Acampamento. Sem prova independente da posição do alvo, a montagem com complementos ainda recusa as mecânicas de campo.

## Matriz de atividades

| Complemento conferido | API server-side usada | Proteção positiva | Lacuna para permissão |
| --- | --- | --- | --- |
| BigBangSafari 0.1.0 | `BigBangSafari.restrict(Player)` | Participante ou jogador sem permissões administrativas na área protegida. | `false` também pode vir de serviço não pronto ou do bypass de operador. Falta perímetro do alvo. |
| BigBangDungeon 1.6.3 | `DungeonApi.isInExpedition(UUID)` | Participação/recuperação registrada. | Posição absoluta e visitantes fora da sessão. |
| BigBangGyms 0.4.0 | `Hooks.locked(ServerPlayer)`, `Hooks.blockedTravel(ServerPlayer)` | Desafio/viagem bloqueada pelo mod. | Prontidão do serviço, área, fila e espectadores. |
| BigBang Tournaments 1.1.0 | `TournamentBattleService.isPlayerInBattleSession(UUID)`, `TournamentStateService.isPartyLockedForTournament(server, UUID)` | Sessão ou equipe bloqueada. | Área, espectadores e transição de estado. |
| RCT API 0.16.2-beta / RCT Mod 0.19.2-beta | `BattleState.findFirst(PokemonBattle)` | Batalha ativa reconhecida pelo RCT. | Admissão/área fora de batalha. `LevelUtils.levelCap(Player)` fornece o teto, mas não confirma a ordem da aplicação de XP. |
| Raid Dens 0.14.7+1.21.1 | `RaidJoinHelper.isInQueue(Player)`, `isParticipatingOrInQueue(Player, false)` | Fila ou participação. | Área, transição de encerramento e reconciliação. O segundo argumento permanece falso para manter a chamada de consulta sem atualização implícita. |
| BigMinecraftAddons 0.4.3 | `Missions.permanentInventoryAvailable(ServerPlayer)` | Inventário permanente indisponível. | O retorno positivo não cobre todas as atividades. |
| Outros complementos | Sem provedor certificado | \- | Cobertura desconhecida. |

A consulta que libera efeitos em uma montagem com complementos exige resposta do próprio provedor para dimensão, posição do jogador, alvo quando houver, influência temporária de inventário/equipe, fila, espectador, sessão e cenário em recuperação. Deve distinguir `CLEAR`, `PROTECTED` e `UNKNOWN` e marcar `UNKNOWN` antes do carregamento ou se ficar fora da versão homologada. Se o provedor só dispõe de uma consulta parcial, ela pode vetar.

## Efeitos V2

| Efeito | Resultado na HML10 |
| --- | --- |
| Rota de Campo, Acampamento e Pulso | Implementações experimentais da HML9, desligadas por padrão. HML10 acrescenta o diagnóstico e conserva os vetos em montagens com complementos. |
| Incubação e XP de eclosão | Bloqueados. Falta serial emitido no pasto, consumo único verificado e recibo confirmado ao fim da entrega. Contrato proposto em [COBBLEMON-BREEDING-CONTRACT.md](COBBLEMON-BREEDING-CONTRACT.md). |
| Bônus de XP do Pokémon | Bloqueado. Falta uma integração com o limite efetivo do RCT no ponto em que o XP nativo é confirmado, com deduplicação e prova de que o máximo é preservado. |
| Reembolso de Poké Bola | Bloqueado. O cálculo da captura precede o estado terminal. Falta sinal que associe a bola básica consumida a uma tentativa concluída e garanta que não existe devolução nativa para esse débito. |

## Resultados

- Fabric compilado e remapeado com 12 testes focais aprovados. NeoForge compilado.
- Cliente real no Safári original. Ingresso diário, entrada na Floresta, veto do Pulso e saída voluntária. Diagnóstico `UNKNOWN → PROTECTED → UNKNOWN`. Nenhum recibo ou reserva no SQLite após encerramento.
- Cliente real no stack mínimo. Scanner em alvo de spawn natural: 18 XP uma vez. Rota de Bidoof: `minecraft:plains`, rejeição de espécie mítica e recarga na repetição. Uma reserva persistida após reabrir o SQLite.
- Boot e encerramento sem Cobblemon e com Cobbreeding, RCT, Dungeon e Raid Dens. Nessas montagens, o teste com complementos cobre inicialização, sem percurso completo de raid, arena, ginásio ou RCT. As demais APIs da tabela constituem a matriz de contratos verificados nos artefatos.
- Sem ensaio de eclosão autenticada, bônus de XP ou reembolso terminal. Nenhum desses efeitos é aceito na configuração.

## Repetição do laboratório

Execute `tools/pokemon-fabric-lab.py` em namespace de rede com somente loopback, usando a montagem Fabric descartável. O caso `--case safari --safari-jar <JAR original> --client-helper <helper offline>` usa o ingresso diário, entrada e saída do próprio mod, com área configurada no mundo descartável. O cliente é um jogador comum. O servidor consulta o estado pelo console. O script usa Xvfb, verifica processo, socket e Xauthority, e rejeita display, PID e credencial que não pertençam ao laboratório.

`--case without` exige inicialização, status, ausência do diagnóstico opcional e do banco Pokémon, e salvamento limpo. `--case complements` exige inicialização com RCT, Cobbreeding e complementos fornecidos, guarda de campo fechada e encerramento limpo. Cada caso cria seu próprio mundo.

O pacote CurseForge em consolidação não inclui a expansão Pokémon. O JAR candidato é de laboratório. Rollback em laboratório restaura o JAR HML9 e preserva o banco. A HML10 não migra o SQLite.
