# Painel de Skills no Celular do Treinador

Use **Celular → Skills** ou `/skills`. A estrela leva ao poder geral no pódio. O guia abre resumo, posição, recargas e ajuda. A trilha Pokémon consulta o mesmo perfil da extensão Fabric. Clique nos cartões e use a roda ou as setas para mudar de página. **Voltar** ou Esc retorna uma etapa, **Início** abre a primeira página de Skills, **Celular** abre a central e **Fechar** sai.

A grade mostra 19 clássicas e quatro trilhas Pokémon quando a consulta está disponível. A barra mede o nível atual. O saldo indica XP total, seguido do que falta para o próximo nível. Fundição e Salvamento mostram suas origens. Clique no ícone da ficha para ver o próximo marco e em cada efeito para ler seus requisitos. Em **Guia e recargas → Recargas**, clique em **Atualizar** para consultar os tempos de novo.

O painel é de consulta. Os efeitos dependem de configuração, área, alvo e equipamento. A ficha indica os recursos em teste e o que está desligado ou em observação. Preparar, ativar, acampar, usar Pulso ou escolher parâmetros de rota e comparação continuam nos controles e comandos originais. Nenhum comando administrativo faz parte do menu.

## Compatibilidade

No Fabric, o servidor fornece a página `bigbangskills:panel` sobre `bigminecraftaddons:service_v1`. A seleção de ações é do servidor, com o próprio jogador como origem. O cliente Porto anterior usa sua tela genérica e lore. Sem registro do serviço ou com `-Dbigbangskills.legacyMenu=true`, abre o baú de cinco linhas. NeoForge conserva o baú. A imagem abaixo ilustra o modelo anterior.

![Grade direta e alternativa por categoria, com dados fictícios](menu-skills.png)

Na tela de baú, passe o mouse sobre os itens para ler a ficha. Só os itens marcados com **» Clique** executam ações. Na tela genérica do cliente anterior, abra o cartão para consultar o texto completo. O nível, o XP e os benefícios refletem o momento em que a ficha abriu. Reabra para atualizar.

`/skills texto` mantém o resumo. Continuam disponíveis `/skills mining`, `/skills top mining`, `/skills ability` com os argumentos e os comandos Pokémon. Administração permanece separada.

## Preparar e usar

Na escala Retro, o primeiro grau de Ruptura chega no 1, Golpes Serrilhados no 50 e Contra-Ataque no 200. Use `/skills espada` para conferir o saldo. Com 57.200 XP você ficará no nível 40 e precisará de mais 18.300 XP para recuperar Golpes Serrilhados. A troca de escala preserva o XP.

Com uma espada na mão principal, clique com o botão direito ou use `/skills ability swords serrated_strikes`. Se a configuração exigir, agache. O aviso **em preparo** abre uma janela de 80 ticks, cerca de quatro segundos a 20 TPS. Acertar um alvo válido inicia o efeito e a recarga. No nível 50 são três segundos de efeito e 240 de recarga com as regras padrão. Trocar de ferramenta, sair ou deixar a janela expirar cancela o preparo. Em Mineração, a Super Quebra também espera a primeira quebra válida. A Mineração Explosiva segue outra regra. O comando `/skills ability mining blast_mining` inicia o efeito e a recarga imediatamente. Para detonar TNT, agache e clique nela com a picareta ou o detonador.

## Comandos de consulta

| Comando | Resultado |
|---|---|
| `/skills ajuda` | Lista de consultas com atalhos clicáveis. |
| `/skills top` | Poder geral no chat, com dez jogadores por página. |
| `/mctop` | No Fabric com Leaderboards 0.3.0 e Addons compatível, abre o pódio de cinco em cinco com consulta pessoal. |
| `/mctop smelting` e `/mctop salvage` | Nível derivado de Fundição ou Salvamento. Só entram perfis com progresso nos pais. |
| `/mctop hunter`, `breeder`, `trainer` ou `researcher` | Ranking de cada trilha ativa por XP creditado. Não altera o poder geral. |
| `/skills top 2` | Segunda página do poder geral. |
| `/skills top espada` ou `/mctop swords` | Top de Espadas por XP acumulado. |
| `/bigbangskills top espadas 2` | Segunda página de Espadas. |
| `/status top mineração` | Classificação de Mineração. Também aceita `mineracao` e `mining`. |
| `/skills rank` ou `/mcrank` | Sua posição geral e nas habilidades com XP. Clique na posição para abrir a página correspondente. |
| `/skills rank espada` | Sua posição em Espadas. |
| `/skills status`, `/skills stats` ou `/mcstats` | Poder, XP acumulado e níveis das habilidades principais. Clique no nome para consultar a ficha. |
| `/skills espada` | Progresso, desbloqueios, recargas e regras de Espadas. |
| `/skills recargas` ou `/mccooldown` | Níveis exigidos, habilidades prontas, efeitos ativos e tempo restante. |

`/bigbangskills` e `/bbs` apontam para `/skills`. Os atalhos externos, inclusive `/status` e `/stats`, só são registrados se o nome estiver livre. O comando `/top` continua reservado ao teleporte do Essentials. O console pode consultar o top. A equipe com permissão de nível 2 também pode usar `/mcrank NomeOnline` para consultar outro jogador. Nomes de habilidades têm preferência sobre nomes de jogador. O acesso do piloto vale para todas as consultas e para as posições exibidas.

### Como a classificação funciona

O poder soma os níveis das habilidades principais habilitadas. Em Retro, as 17 começam no nível 0. Com apenas Espadas no 50, o poder é 50. Ganhar o nível 1.001 acrescenta um ponto de poder, mesmo quando os bônus já atingiram o limite. Para aparecer no top é preciso ter XP positivo. Fundição e Salvamento usam a média das habilidades de origem. As quatro trilhas Pokémon usam progressão própria e continuam em `/skills pokemon`.

O XP acumulado desempata o poder geral e define a ordem de cada habilidade. Em empate de XP vem primeiro a atualização mais recente e depois a ordem estável do identificador do jogador. O chat mostra o nome do perfil online ou o último nome disponível no cache local do servidor. Se o nome estiver ausente, aparece “Jogador desconectado”.

As posições incluem perfis offline e podem levar até 30 segundos para refletir novas ações. Os comandos de leitura não concedem XP, gastam recargas ou emitem chaves. A equipe mantém o diagnóstico de banco separado em `/skillsadmin status`.

As referências comportamentais são [McTopCommand](https://github.com/mcMMO-Dev/mcMMO/blob/ad8444c2f394ee97c510acdfc7b23623885b071c/src/main/java/com/gmail/nossr50/commands/player/McTopCommand.java), [McRankCommand](https://github.com/mcMMO-Dev/mcMMO/blob/ad8444c2f394ee97c510acdfc7b23623885b071c/src/main/java/com/gmail/nossr50/commands/player/McRankCommand.java) e [McstatsCommand](https://github.com/mcMMO-Dev/mcMMO/blob/ad8444c2f394ee97c510acdfc7b23623885b071c/src/main/java/com/gmail/nossr50/commands/player/McstatsCommand.java) na revisão fixa do mcMMO.

## Rodada Retro da HML26

No [Retro 3](audits/2026-12-27/fases-2-8/RETRO-3.md), a ficha de Adestramento mostrou Chamado da Natureza bloqueado e a de Corte de Madeira mostrou Lenhador desativado. Em 960 × 640, o aviso do inicial pode se sobrepor à dica. O chat de Mineração separa o uso imediato da Mineração Explosiva do preparo da Super Quebra.

A [verificação de Retro 2](audits/2026-12-27/fases-2-8/RETRO-2.md) inclui o cenário `closeRanking` em Fabric e NeoForge. Ele envia os tipos de clique do inventário, inclusive uma sequência de arraste, abre o ranking sem cache, fecha enquanto aparece “Carregando” e aguarda o resultado no chat. O painel continua fechado, o cursor vazio e a espada e os 1.020 XP permanecem no perfil de teste. Na montagem Fabric, a conferência visual inclui dois clientes, menu, ficha, XP zero, preparo, classificação e trilhas Pokémon.

## Validação de 27/12/2026

Esta seção registra a rodada anterior ao candidato Retro.

Os 293 testes automatizados passaram com SQLite e MySQL isolados. A consulta foi exercitada com 513 perfis, incluindo um jogador com duas habilidades na virada do lote SQL. Foram verificados os empates, o limite de nível, o filtro do piloto, o isolamento por escopo, os saldos pendentes e a retirada do ranking após zerar o XP.

Os 12 GameTests passaram em cada loader. O cenário `rankings` executou comandos com um jogador de teste conectado e 11 perfis offline. Verificou as mensagens entregues pelo servidor, a navegação por cliques no inventário e a manutenção do saldo. A primeira execução revelou que o GameTestServer pode iniciar sem cache de nomes. A consulta passou a aceitar essa condição. O teste usa conexão em memória. Naquela rodada faltava a avaliação visual na montagem.

## Roteiro de regressão para cada nova montagem

1. Em ambiente isolado com dois perfis, testar escala automática e a maior escala possível. Conferir as fichas de Adestramento e Corte de Madeira e as bordas dos textos.
2. Conferir nível inicial, progresso parcial, habilidade em uso e limite. Comparar os valores do ranking com o comando. Fechar antes da resposta assíncrona e conferir que o menu não reabre.
3. Verificar clique direito, Shift, arraste, teclas numéricas, descarte e clique duplo. Conferir cursor, inventário e ausência de ações administrativas.
4. Conferir o estado de cada trilha com `/skills pokemon`. A integração de gameplay é independente deste painel.

## Troca coordenada

Antes da janela, conferir que o candidato contém o menu e todas as alterações Pokémon aprovadas. Se o master tiver avançado, reconstruir o JAR integrado com os parâmetros de build público, Cobblemon e Kotlin, repetir os testes e calcular novo SHA-256. Não instalar dois JARs de Skills. Durante a parada autorizada, guardar cópia do JAR e configuração vigentes, conferir o hash e substituir apenas o JAR. Preservar bancos e configurações. Aguardar a partida coordenada e validar versão, log e permissões. Se precisar voltar da escala Retro, seguir o [procedimento de retorno](audits/2026-12-27/fases-2-8/README.md#retorno-em-futura-janela-autorizada), inclusive a exportação das recargas antes de reabrir o leitor anterior.
