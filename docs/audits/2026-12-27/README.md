# BigBangSkills em 27 de dezembro de 2026

## Escopo e referência

A revisão partiu de `45acbc5` em `master`. O checkout local estava em `3fc134f`. Entre os dois pontos entraram 88 commits em 177 arquivos, incluindo as trilhas de campo, proteções de atividades, persistência, combate, configuração e menus. Consulte também a [matriz histórica de paridade](../FULL_SKILL_PARITY_AUDIT.md). As medições abaixo distinguem o servidor observado, os testes dos adaptadores e os cálculos do núcleo.

O [mcMMO na revisão de referência](https://github.com/mcMMO-Dev/mcMMO/blob/ad8444c2f394ee97c510acdfc7b23623885b071c/src/main/resources/advanced.yml#L30-L44) habilita o lembrete de recarga e desliga a cópia para o chat. O [NotificationManager](https://github.com/mcMMO-Dev/mcMMO/blob/ad8444c2f394ee97c510acdfc7b23623885b071c/src/main/java/com/gmail/nossr50/util/player/NotificationManager.java#L130-L155) separa os canais. A [preparação da habilidade](https://github.com/mcMMO-Dev/mcMMO/blob/ad8444c2f394ee97c510acdfc7b23623885b071c/src/main/java/com/gmail/nossr50/datatypes/player/McMMOPlayer.java#L1100-L1113) considera o estado e o tempo restante. O BigBangSkills preserva a ativação direta e separa a intenção do comando da tentativa automática.

- Cliques antes do desbloqueio, em contexto proibido ou com o efeito ativo ficam silenciosos. Ativação e recarga usam a barra de ação. Um novo lembrete automático exige cinco segundos sem tentativa. A recarga continua valendo na reconexão.
- O comando explícito mostra o nome, o nível exigido, a necessidade de agachar, a indisponibilidade ou os segundos restantes arredondados para cima. Um erro ao gravar a recarga tem aviso próprio. Mensagens de XP usam janelas de 500 ms por jogador e habilidade. Uma subida de nível permanece no chat.
- PT-BR é o padrão do servidor. Para os textos clássicos, `-Dbigbangskills.language=client` aceita o idioma inglês do cliente e usa português nos demais casos, e `-Dbigbangskills.language=en` força inglês. Menus gráficos, prática e trilhas Pokémon permanecem em português. Os IDs de comandos, itens, espécies e biomas continuam sendo identificadores técnicos.
- As quebras secundárias ficam desligadas por padrão enquanto não houver validação de todas as proteções de área. Lenhador e suas duas passivas dependentes aparecem desativados. A ativação recusada preserva a recarga. A escavação ativa mantém as tentativas extras de tesouro no bloco quebrado. O laboratório não libera quebras desprotegidas.

## Servidor BigMonCraft Ruínas

Amostra de leitura em 27/12 às 17h44 de Brasília. Os números dos bancos são acumulados até a consulta. Os registros de inicialização e de vitórias são do dia 27, incluindo arquivos rotacionados.

- O servidor carregou **HML22**. O arquivo ainda usava o nome de HML16. O SHA-256 observado foi `f52af5cb93b1aa03d9c700a3fb3561fda496926a718eb4309e529810b5001aed`. A base local HML24 tem contratos de provedores diferentes. Um JAR de laboratório não deve substituir o carregado sem validar o conjunto de mods da montagem de destino.
- Três inicializações indicaram adaptador 1.8.4 ativo e contexto válido. A busca por avisos, erros ou exceções com o nome BigBangSkills não retornou linhas. Cada inicialização emitiu um aviso separado sobre o XP experimental de captura. Uma interrupção entre a gravação do Pokémon e a do XP pode provocar divergência. A situação é uma limitação conhecida. Não há prova de divergência de inventário nesta amostra. O log do servidor não registra cada aviso enviado ao cliente.
- As 19 skills estavam habilitadas, curva linear, multiplicador geral 1, retornos decrescentes desligados, sem exigência de agachar. O PvP estava desligado nas 19 skills. Recompensa de PvP e tesouros adicionais da pesca estavam desativados. Não havia armas externas mapeadas.
- Nos dois arquivos SQLite, `quick_check` retornou `ok`. Os 3.556 lançamentos clássicos de quatro perfis foram positivos. A soma de 289.236,6712 XP confere com 18 saldos. A comparação por jogador, habilidade e escopo não encontrou diferença superior a 0,0001 XP. Por origem foram 3.448 quebras, 99 quedas, 5 integrações, 2 reparos e 2 parcelas de fundição. Uma parcela é um lançamento contábil. Duas parcelas podem vir de uma única retirada.
- Acrobacia concentrou cerca de 41,4% do XP em 99 quedas, com máximo individual de 9.534,328 XP. O valor de 600 XP por bloco acima de três e a distância fracionária explicam valores altos e decimais. Essa concentração merece acompanhamento. A amostra sozinha não permite distinguir saltos legítimos de repetição intencional.

### Matriz das 19 skills

A [lista das 81 habilidades e 353 graus](habilidades.csv) e as [57 simulações de progressão](ritmos.csv) foram geradas por `tools/audit.sh` com cópias temporárias das tabelas de Ruínas. Conferimos a paridade dos 201 textos clássicos em inglês e PT-BR, incluindo os argumentos de formatação. A coluna `disponivel` descreve a configuração interpretada pelo código corrigido, antes de checar o nível do jogador e o contexto de cada ação.

Dezesseis entradas têm restrição explícita. O servidor zerou a chance de Esquiva e de Desviar Flechas. Atordoamento do arco, Desarmar e os oito efeitos de limite dependem do PvP nesta configuração. Caçador Mágico depende dos tesouros extras da pesca. As outras três são as habilidades de Corte de Madeira que exigem quebra secundária. O painel e os detalhes em texto passaram a identificar essas restrições. A disponibilidade de uma lança ainda depende do mapeamento de um item.

Os pontos de XP são totais do banco clássico no instante da leitura. Zero significa ausência de lançamentos diretos na amostra. Fundição e Salvamento têm nível derivado. Os testes de combate usam um zumbi novo por golpe. As contagens de habilidades incluem ativas e passivas.

| Skill | Habilidades | Lançamentos | XP | Validação local e observações |
|---|---:|---:|---:|---|
| Acrobacia | 2 | 99 | 119.627,4516 | Queda pela rotina nativa após a proteção de entrada. Outra queda logo após teleporte não credita XP. Esquiva respeita PvE e PvP. |
| Alquimia | 2 | 0 | 0 | Bancada com dono e transição de água para poção estranha. Repetir o aviso de conclusão preserva 666 XP. |
| Arco | 4 | 0 | 0 | Flecha disparada com arco, espada na mão ao atingir. Crédito em Arco e zero em Espadas. |
| Machados | 6 | 0 | 0 | Golpe primário com machado de ferro. Dano sintético posterior não duplica XP. |
| Bestas | 3 | 0 | 0 | Projétil de besta separado de arco e da arma atual. Tratado projétil sem arma de origem. |
| Escavação | 2 | 1.215 | 48.580 | Terra natural com pá vale 40. Tesouros da escavação ativa continuam no bloco inicial. |
| Pesca | 6 | 0 | 0 | Um bacalhau vale 100. Repetição imediata não gera novo crédito. Item de outro mod com o mesmo nome requer registro próprio. |
| Herbalismo | 7 | 126 | 2.420 | Trigo verde vale zero, maduro vale 50. Bônus de drops no NeoForge usam pilhas separadas. |
| Maças | 3 | 0 | 0 | Golpe primário e tentativa sintética. Recibo limitado à vida perdida. |
| Mineração | 6 | 2.099 | 109.905,5 | Pedra vale 15. O minério de diamante colocado chegava a pagar 2.400 no Fabric e agora paga zero. A tentativa de abrir baú preserva a recarga. |
| Reparo | 3 | 3 | 7.884,2519 | Primeiro clique sem consumo. Segundo clique repara, debita um lingote e dá XP. Inclui a parcela da Fundição na amostra. |
| Salvamento | 2 | 0 | 0 | Média de Reparo e Pesca. Específico para o item e local confirmados. Trocar de posição na barra ou de nome exige nova confirmação. |
| Fundição | 3 | 0 | 0 | Média de Mineração e Reparo. Uma retirada de ferro credita 12,5 em cada uma. A segunda notificação do mesmo resultado não paga novamente. |
| Lanças | 3 | 0 | 0 | Um graveto configurado como lança validou o encaminhamento no laboratório. Nenhum item adicional foi configurado em Ruínas. |
| Espadas | 5 | 0 | 0 | Golpe primário, rejeição de dano indireto indevido e limites de vida e dano absorvido. |
| Adestramento | 10 | 5 | 49,4677 | Lobo novo vale 250 e cavalo novo vale 1.000. Repetição e invocação não dão XP de domesticação. Os lançamentos reais foram de integração. |
| Tridentes | 2 | 0 | 0 | Golpe corpo a corpo de tridente, com rejeição de evento sintético. O teste não cobre todas as trajetórias possíveis. |
| Desarmado | 7 | 0 | 0 | Golpe com a mão vazia. O desvio de flechas respeita a configuração de combate. |
| Corte de Madeira | 5 | 9 | 770 | Carvalho natural vale 70. Lenhador indisponível com a proteção normal. O comando informa a restrição. |

O simulador de perfis percorreu 645 ações e fatores, 275 parâmetros de fórmula e 57 combinações de skill e perfil. O cenário iniciante estima 128 minutos até o nível 5 minerando 30 minérios de ferro por hora. Com 20 zumbis de 20 pontos de vida por hora, uma arma sem bônus levaria cerca de 4.290 minutos. Esses ritmos são hipóteses de comparação. Vale medir tempo efetivo por atividade antes de rever a curva ou os multiplicadores. A correção não recalculou saldos anteriores.

### Trilhas Pokémon e recompensas

| Trilha | Produção | Regras e validação |
|---|---|---|
| Criador | 393 eclosões de sete espécies em um perfil. 32 créditos de 10 XP, total de 320. | A reprodução em ordem de gravação explicou os 361 zeros. Em 256 casos a espécie já tinha três créditos no dia, em 93 já havia dois créditos nos últimos 60 segundos e em 12 ambos os limites se aplicavam. |
| Treinador | O log registrou 155 vitórias sem comprovação inicial válida e nenhum lançamento de XP. | O teste de campo obteve 10 XP com um parceiro de nível 5 contra um selvagem de nível 3. É necessário usar um golpe válido e o nível do alvo deve alcançar 60% do maior nível participante. |
| Caçador Pokémon | Houve sinal de captura, sem lançamento de XP. | O teste de campo obteve 12 XP ao capturar o mesmo indivíduo pesquisado. O recurso de crédito por captura continua experimental. |
| Pesquisador | Sem lançamentos. | A primeira leitura com a Pokédex de um selvagem comum valeu 18 XP. Uma nova ficha requer encontro e habitat elegíveis. |

A montagem observada exige proveniência de surgimento natural, área permitida e espécie comum do catálogo para pesquisa, captura e vitória. O diagnóstico antigo de vitória agrupava várias causas. Não é possível atribuir as 155 recusas a uma espécie, região ou evento específico. Agora há contadores por etapa, sem identificadores pessoais, com a primeira ocorrência, cada centésima e o fechamento da sessão. Uma partida pode falhar na etapa inicial e no encerramento. Não some os contadores para contar partidas. O comando de cada trilha informa requisitos e limites, inclusive a lista de 14 espécies quando aplicável.

As chaves físicas estavam desligadas. Apenas Treinador e Pesquisador podem gerar marcas de teste, no máximo uma por minuto compartilhado. Sete marcas completam uma chave virtual. A cada quarta chave o tipo muda para `teste2`. Os limites são 18 chaves por dia e 126 por semana. Nenhuma marca, chave ou reserva de efeito foi registrada no banco observado. As eclosões não geram marcas. O novo retorno usa o resultado da mesma transação que grava XP, bônus e decisão de marca. Repetição não gera novo aviso de crédito. O jogador recebe no máximo um aviso de limite a cada 600 ticks.

## Ensaios e limites

- Java 21, Minecraft 1.21.1. `./gradlew --offline --no-daemon --max-workers=3 build :persistence-sql:test --rerun` com 289 testes aprovados, sem falhas ou exclusões, em banco MySQL 8.0.46 exclusivo com as variáveis de teste configuradas. Também há ensaios de SQLite, repetição de eventos e concorrência de chaves. Nunca aponte os testes de escrita para a produção.
- Ainda no núcleo clássico, `tools/test-runtime-crash.sh` passou com SQLite e com MySQL em rede isolada. Simulamos encerramento antes da gravação, depois de uma recusa e após a confirmação do banco antes de o servidor processar a resposta. Em cada cenário houve uma única revisão de 900 XP. A habilidade estava em recarga aos 34 segundos e voltou aos 240. Com a fila limitada, os 32 créditos aceitos totalizaram 480 XP e 16 tentativas foram recusadas. No ensaio de volume, os mesmos 336 recibos somaram 5.040 XP em duas releituras. Essa recuperação cobre o progresso clássico. O armazenamento de capturas do Cobblemon é independente.
- `tools/gametest.sh --offline` no Fabric e `tools/gametest.sh neoforge --offline` no NeoForge. Nos dois loaders passaram os 11 cenários. O coordenador usa o lançador local com orçamento reduzido. O primeiro uso pode precisar baixar dependências, caso em que se omite `--offline`. Os mundos são temporários. O relatório XML e os logs ficam nos diretórios de resultados de cada loader.
- Os 11 cenários por loader usam um ServerPlayer no mundo de teste, conexão em memória, perfil SQL e eventos dos loaders. Verificam os pacotes de saída, inclusive cor e destino. Em 200 tentativas automáticas bloqueadas não houve aviso. O comando explícito indicou o nível 5 em Mineração. Depois do desbloqueio houve uma ativação em 100 cliques, zero mensagens em outra sequência de 100 durante a recarga e resposta com segundos ao comando. O teste do menu abriu o inventário de consulta. Os testes de alquimia e pesca acionam diretamente os pontos de integração, sem esperar ciclos inteiros de produção.
- O primeiro ensaio do NeoForge falhou ao aplicar a injeção do pistão. Corrigimos o retorno booleano e delimitamos as assinaturas de teleporte e funil. O teste de queda usa a rotina nativa comum aos dois loaders, depois dos ticks de proteção inicial. Os testes do Fabric reproduziram crédito de minério colocado, domesticação duplicada e consumo de item trocado antes das correções.
- O ensaio de campo usou Fabric Loader 0.20.1, API 0.116.19 e Cobblemon 1.8.4, mundo plano isolado, um cliente real em tela privada e uma tabela de surgimento que favorece uma espécie elegível. As três ações foram confirmadas após fechar o servidor e reabrir o banco. Em uma segunda execução, verificamos a rota de campo, a recarga e a apresentação no cliente. O aviso de nível apareceu em amarelo e o crédito de captura em verde. A trilha de Criador foi conferida pelo histórico real, pela transação e pelos testes de limites.
- `tools/test-loader-guards.py` verificou 60 propriedades estruturais. Passaram também os ensaios de mundo da explosão, áreas de spawn, atividades protegidas, relatório de chaves e os perfis históricos de mineração e das 19 skills. A primeira pasta de mods usada para consultar assinaturas tinha Safari 0.1.0, sem o método necessário. A repetição com os JARs verificados de cada montagem passou nos 13 contratos de cada uma, inclusive a verificação adicional dos vetos de Coroa na HML24.
- O teste não homologa todas as combinações de 81 efeitos, bônus de mods externos, eventos simultâneos, latência ou quedas de energia. A montagem completa de Ruínas não foi iniciada no laboratório. Não houve instalação, reinício, ajuste de configuração ou alteração de dados em produção, nem execução do CI remoto.

## Artefatos para homologação

- Os JARs clássicos de Fabric e NeoForge e a variante Fabric HML24 partem de `9ffc054`. Os GameTests são da montagem clássica. A verificação com cliente e Cobblemon usou builds privados de laboratório, anteriores ao último ajuste do painel em `9ffc054`.
- Para conferir a compatibilidade com os provedores de Ruínas, aplicamos as correções de `45acbc5..9ffc054` em uma cópia isolada de `0dc14e7`, base da HML22. Em `VitrinePack` ajustamos apenas o identificador da versão do mod para que a validação dos sete provedores continue obrigatória. Os 35 testes do módulo Fabric passaram também nessa variante.
- O candidato `bigbangskills-fabric-0.1.0-hml.22-auditoria.1.jar` tem SHA-256 `04afdbf241adc518faca5ec25090e0f1103779592bd1415e482c7319a704a38a`. O pacote de evidências acompanha os dois patches e as instruções de compilação. A homologação com o conjunto completo de mods continua pendente.

## Antes de disponibilizar

1. Conferir a montagem que será usada. Entre os sete provedores, Essentials, Gyms e Addons são diferentes na HML24. Os sete JARs inspecionados da HML22, incluindo Gyms 0.5.4, coincidiram com os respectivos hashes observados no servidor. O ensaio HML24 anterior estava marcado como parcial por pressão de memória. Esta revisão não altera essa decisão de liberação.
2. Em uma cópia isolada do pacote escolhido, repetir o fluxo com dois jogadores, o catálogo de surgimento real, áreas protegidas, batalha, captura e eclosão. Conferir permissões, saldos antes e depois de reconectar e os novos contadores por motivo. Chaves virtuais continuam sem entrega física.
3. Para ativar é necessário trocar o mod do servidor em uma janela autorizada e reiniciar. Não há alteração obrigatória de cliente, esquema ou curva de XP. Para reverter, restaurar o JAR anterior correspondente ao mesmo conjunto de provedores e reiniciar. Preservar os dados e os registros de XP.
