# HML11 · Contexto de instâncias e critérios para os efeitos pendentes

## Integração opcional e somente leitura

O BigBangSkills consulta Big Bang Instances 1.0.0, API major 1, por meio de `BigBangInstances.service(MinecraftServer)`. A consulta usa `InstanceService.sessionOf(Entity)` para participantes, `sessions()` e `SessionView.observers()` para observadores e `SessionSettings.dimension()/bounds()` para interseção do jogador com o perímetro de sessões abertas. O adaptador só carrega com essa versão instalada. Falha de enlace, API indisponível e ausência de cobertura continuam bloqueando efeitos. Uma sessão que não aparece na API não oferece permissão.

O código autorizado do BigBangDungeon 1.7.4 (`6793e2e`) requer Big Bang Instances e cria a sessão em `Arena` com dimensão e limites do mapa. Isso dá cobertura adicional quando a sessão existe e é publicada nesse serviço. O JAR 1.6.3 da HML10 continua com o veto próprio de `DungeonApi.isInExpedition(UUID)`. A recuperação da versão 1.7.4 não tem certificação pelo adaptador dessa API. O laboratório de instâncias usa o exemplo oficial do provedor. Ele não certifica uma expedição completa nem substitui a homologação do JAR de Dungeon efetivamente instalado.

## Validação HML11

- Fabric compilado e remapeado com 12 testes focais aprovados. O servidor iniciou e salvou sem Cobblemon.
- Com cliente Fabric em Xvfb privado e o exemplo oficial de Instances, o diagnóstico em uma sessão real passou por `UNKNOWN → PROTECTED → PROTECTED → PROTECTED → UNKNOWN`: fora da sessão, visitante no perímetro, membro, visitante após sair e fora do perímetro. O Pulso foi recusado e nenhum XP ou uso de efeito foi persistido.
- O teste cobre a integração com a autoridade de instâncias usando `--case instances --instances-jars <API> <exemplo> --client-helper <helper offline>`. A consulta de observadores tem cobertura de contrato, sem cenário separado no cliente. Dungeon, Gyms, RCT e Raid Dens mantêm as lacunas de percurso nativo abaixo.

## Próximas integrações por dependência

| Dependência | Evidência e limite | Alteração ou ensaio necessário |
| --- | --- | --- |
| BigBangDungeon | O adaptador HML10 consulta `DungeonApi.isInExpedition`. O código que usa Big Bang Instances publica dimensão e perímetro de uma sessão ativa em `Arena`. | Validar versão de Dungeon com Big Bang Instances, admissão, visitante, espectador e recuperação após desconexão. Cobrir fila e mapas antes da abertura da sessão. |
| BigBangGyms 0.4.0 e torneios 1.1.0 | `Hooks.locked` e `blockedTravel` reportam desafios e bloqueio de viagem. A liga usa uma verificação interna de área. As APIs de torneios da HML10 cobrem partida e equipe. | Expor consulta pública e somente leitura para área, fila, visitante, espectador e troca de estado, com retorno distinto para serviço não pronto. Validar arena real, inclusive antes da primeira batalha. |
| RCT API 0.16.2-beta / RCT Mod 0.19.2-beta | `BattleState.findFirst(PokemonBattle)` é prova de batalha. `TrainerManager.getBattle(UUID)` é candidato adicional para a fase registrada pelo RCT, sem prova de cobertura de fila ou perímetro. | Confirmar ciclo do registro numa disputa real e transições de entrada, término, desconexão e sessão em recuperação. Uma consulta sem registro não autoriza efeito. |
| Raid Dens 0.14.7+1.21.1 | `RaidJoinHelper.isInQueue` e `isParticipatingOrInQueue(player, false)` são consultáveis. Nenhuma das duas informa a cobertura do perímetro e a reconciliação de sessão. | Exercitar fila nativa, participação, espectadores e fim da raid. Uma autorização futura precisa cobrir área e contexto do alvo. |
| Cobbreeding 2.4.1 | Os pontos de origem e confirmação estão descritos em [COBBLEMON-BREEDING-CONTRACT.md](COBBLEMON-BREEDING-CONTRACT.md). | O produtor precisa emitir o serial e reconciliar a entrega com o consumo antes de publicar o recibo. O upstream declara uma política contrária a contribuições geradas por LLM. Nenhuma cópia do produtor foi editada ou publicada. |

## Bônus de XP e devolução de bolas

No RCT Mod 0.19.2-beta, `ModServer.onExperienceGained(ExperienceGainedEvent.Pre)` é inscrito em `EXPERIENCE_GAINED_EVENT_PRE` com prioridade `HIGHEST`. Quando `allowOverLeveling` está desativado e existe dono online, o callback calcula a margem usando `Pokemon.getExperienceToLevel(TrainerPlayerData.getLevelCap())` e limita o valor do evento por essa margem. Cobblemon 1.8.4 fornece `BattleExperienceSource.getBattle()` e `getFacedPokemon()`, suficientes para correlacionar a origem com uma batalha observada, sem provar a escrita final. A integração precisa aplicar o bônus uma única vez à operação de XP dessa batalha, chegar ao menor valor entre o ganho desejado e a margem válida e confirmar que o resultado de `ExperienceGainedEvent.Post` coincide com o estado persistido. Usar um callback posterior para acrescentar XP sem recalcular a margem poderia desfazer o clamp. Antes de habilitar, exercitar ao menos margem zero, margem menor que o bônus, cap alterado durante encontro, Pokémon múltiplos, replay, derrota, partida protegida e configuração real de `allowOverLeveling`.

Em Cobblemon 1.8.4, `EmptyPokeBallEntity.getCaptureFuture()` não informa a baixa de inventário. O cancelamento de `ThrownPokeballHitEvent` completa o futuro com `false` antes de chamar `drop()`. A falha de captura em `breakFree` também pode produzir `false`. O caminho positivo completa com `true` antes da inserção na equipe. Assim, o resultado do futuro, o evento de impacto e o cálculo da taxa são insuficientes para autorizar devolução. A integração precisa associar o lançamento real de `PokeBallItem` à baixa de uma bola básica e ao encerramento dessa mesma entidade, com resultado terminal distinguindo cancelamento, drop nativo e consumo definitivo. O recibo de devolução precisa deduplicar por baixa, inclusive após desconexão ou reinício. Testar falha real, cancelamento com drop, captura bem-sucedida, arremesso criativo e replay.

As flags de incubação, eclosão, bônus de XP e reembolso continuam rejeitadas. O pack e a produção ficam fora da HML11.
