# Validação inicial de 30/12/2026

A [homologação no BigMon](HOMOLOGACAO-BIGMON.md) continua estes ensaios com a réplica do pacote completo e registra o candidato mais recente.

O candidato de homologação usa Minecraft 1.21.1, Fabric Loader 0.20.1, Fabric API 0.116.19 e Cobblemon 1.8.4. As execuções de jogo usaram rede isolada, mundo descartável e o lançador local com reserva de memória. O teste mínimo não reproduz o conjunto completo de mods do BigMon.

## Compilação e suítes

O candidato de servidor é `bigbangskills-fabric-0.1.0-hml.26-retro.pokemon.1.jar`. SHA-256 `e0dfa7d4ddff9753fb899369310a14e99ab48330bb92070ba7fb6d41ff6c1b90`. O arquivo tem o marcador de teste público, o adaptador e uma única entrada principal. Não traz as classes de laboratório. A montagem clássica também passou e os dois JARs clássicos ficaram sem o adaptador.

| Suíte | Resultado |
|---|---:|
| JUnit da API | 1 de 1 |
| JUnit comum | 222 de 222 |
| JUnit do Fabric | 59 de 59 |
| Persistência SQL | 81 de 81 com MySQL isolado |
| GameTests do Fabric | 34 de 34 |
| GameTests do NeoForge | 32 de 32 |

São 363 testes JUnit distintos. A montagem comum pula dois testes que exigem MySQL. A repetição do módulo SQL com o banco descartável executou todos, sem falhas. Os 51 testes focados estão incluídos nos totais. Na primeira rodada do NeoForge, um tesouro aleatório interferiu com a medida de XP de escavação. O cenário passou a usar terra infértil de mesmo XP base e as duas suítes foram repetidas.

A verificação de retorno usou os dois JARs de servidor diretamente, sem subir o Minecraft. O JAR anterior, com sufixo `podio.1.reload.1`, registrou 18 XP de pesquisa e reservou uma rota. O candidato leu os saldos e acrescentou 10 XP de pesca. O JAR anterior voltou a abrir o mesmo SQLite e a reconhecer a pesquisa e a recarga. Ao reabrir no candidato, os dois saldos persistiram. Toda repetição do recibo foi recusada. O ensaio verifica a leitura do banco e não cobre a restauração de um mundo inteiro.

## Integração dos provedores

| Montagem | Resultado observado |
|---|---|
| Fabric sem Cobblemon | Servidor inicia e salva sem ativar o adaptador ou criar o banco Pokémon. |
| Cobblemon, Cobbreeding e RCT sem as demais proteções | O adaptador carregou e manteve `activeContext=false`. |
| Provedores de campo com Essentials 1566 | A classe de regiões exigida estava ausente. O campo permaneceu bloqueado. |
| Provedores de campo com Essentials 1641 e configuração de homologação | O JAR público iniciou com `activeContext=true`. Com o cliente conectado, o spawn ficou bloqueado, o campo liberado e a pesquisa, a rota e a captura funcionaram fora do spawn. |

A montagem com os provedores de campo incluiu Addons 0.8.17+porto.5, Gyms 0.5.12, Dungeon 1.7.4, Safari 0.1.5, Instances 1.0.0, Tournaments 1.1.0, Raid Dens 0.14.6, BigBangEventos 0.4.0-SNAPSHOT, Battle Tower 1.11.24, RCT API 0.16.2-beta, RCT 0.19.2-beta, Cobbreeding 2.4.1 e as dependências. Para o Essentials 1.0.2.6 foi necessário incluir LuckPerms 5.4.140 e as bibliotecas locais. O índice de regiões vazio bloqueou o campo apesar da inicialização. Em um mundo descartável com uma equipe de servidor FTB, uma seleção de equipe `spawn` e um chunk protegido, o comando de diagnóstico para o jogador indicou `BLOQUEADO` dentro e `CAMPO` fora. A inicialização bem-sucedida não comprova o comportamento durante todas as atividades protegidas.

## Casos verificados

- A base `3509748` restringia o campo às 14 espécies da lista histórica. A nova verificação de XP resolve o ID no registro em execução. O registro mínimo apresentou 1.025 espécies com 610 entradas de formas adicionais. A consulta de cada ID retornou a própria espécie e todas as formas apontavam para a espécie correta. O Cobblemon marcou 905 espécies como implementadas. Esse número não representa a quantidade de spawns ou de capturas testadas.
- O spawner nativo de um mundo plano com pesos de encontro preparados gerou Pikachu. No perfil mínimo e na montagem com provedores, um mesmo UUID rendeu 18 XP de pesquisa e 12 de captura. Os valores sobreviveram à parada limpa e à reabertura do SQLite. Na montagem com provedores, a recarga de rota persistiu, o servidor registrou um sinal de cada skill e o cliente exibiu uma vez a missão “Sua primeira captura selvagem”. Esse teste não avaliou o resgate da missão nem confrontou as demais missões com o banco do Addons.
- Dois clientes entraram e um reconectou. A Pokédex e a captura nativa de Eevee deram 18 e 12 XP ao mesmo jogador. A consulta sem pista não gastou a recarga, a rota válida trouxe um bioma e a segunda consulta foi recusada. O combate seguinte encerrou antes do nocaute e não houve crédito de vitória.
- Após reconectar o primeiro cliente, dois jogadores com as equipes cheias alternaram quem pesquisava e quem capturava. Os alvos foram Eevee e Pikachu shiny. Para cada alvo o mesmo UUID apareceu nos dois recibos, com jogadores diferentes e marca de variante. Cada jogador ganhou 18 XP de pesquisa e 12 de captura. A entrega no PC foi conferida e a soma ao reabrir o SQLite foi 36 e 24 XP, respectivamente. A primeira tentativa com dois Eevee não emitiu o segundo sinal de pesquisa. O cenário com espécies diferentes testa a atribuição por jogador, sem presumir que toda consulta da mesma ficha gere evento.
- Na sessão de controle com Bidoof, a rota de Mew não consumiu a reserva. A de Magikarp apontou `minecraft:badlands · pesca` e uma nova rota foi recusada enquanto a recarga estava ativa. Com o perfil de Caçador preparado no nível 10, o Pulso alterou a taxa de uma bola básica de 255 para 267 no impacto. O banco reaberto manteve uma reserva de rota e uma de Pulso.
- Em outra sessão, a vitória contra um Bidoof de nível 3 com um parceiro de nível 5 concedeu 10 XP de Treinador. O Acampamento rejeitou espaço vazio e participante sem dano. Em uma repetição, o descanso foi interrompido. Em outra, com uma plataforma isolada após a vitória, a previsão de 3 HP se confirmou após 15 segundos. O Machop passou de 21 para 24 de 25 HP. A segunda tentativa foi recusada e o SQLite reaberto continha uma reserva e um único ganho de 10 XP.
- No perfil mínimo com `battle-capture=true`, o botão Capturar e uma Master Ball contra Bidoof selvagem renderam 12 XP de Caçador e zero de Treinador. O SQLite manteve apenas esse ganho após o encerramento. O JUnit cobre as duas ordens dos eventos de encerramento e captura. A amostra de configuração mantém o recurso desligado para permitir uma avaliação separada na montagem com provedores.
- No cenário com cliente, uma evolução Magikarp → Gyarados iniciada pela API gerou 36 XP. O diário, a primeira página de `/mctop` e a posição de `/skills rank` mostraram o mesmo resultado. A navegação passou por Pokémon, Evolucionista, retorno à grade, Criador, seleção dos dois parceiros e comparação dos seis IVs. O caderno mostrou o próximo marco de cada parceiro.
- A integração de Poké Rod gerou Magikarp pelo método do próprio mod e registrou 10 XP. O aumento conquistado de amizade gerou 18 XP. A restauração simulada de dois fósseis gerou um selo para o exemplar entregue. O outro não foi entregue. O laboratório injeta o evento de fóssil e usa uma ação de pesca controlada. Não simula a operação manual da máquina ou o tempo de espera de uma fisgada. Os três saldos e o selo foram conferidos no banco reaberto após parar o servidor.
- Os 34 GameTests Fabric incluíram a jornada com bioma do mundo, três habilidades e um total persistido de 40 XP. Esse cenário usa ações no ledger, sem eventos do Cobblemon. Os cenários com cliente real acima verificam o adaptador separadamente.
- O JUnit isolado com 51 casos verificou, entre outros, a transação de vitória e dupla, queda e recuperação de amizade, virada semanal às 0h de segunda em São Paulo, concorrência, erro injetado, pendência sem crédito, tentativa de trocar o dono, reinício, marcas, cotas, classificação e privacidade. As 70 verificações estáticas de proteção passaram. O teste de região do Essentials cobriu limites de chunk, dimensão, regras ausentes e sobreposição.

### Atividades protegidas

O teste de compatibilidade isolado com Safari 0.1.0 registrou entrada e saída do cliente. O estado do provedor passou de desconhecido para protegido e voltou a desconhecido. O Pulso foi recusado durante a expedição. Nenhum XP ou reserva de efeito apareceu ao reabrir o banco. O perfil legado não oferece evidência suficiente para liberar o campo. A montagem com os provedores de campo usa Safari 0.1.5.

Em Big Bang Instances 1.0.0 com o mod de exemplo, a política clássica indicou `livre` fora da área, `desconhecido` para um visitante dentro, para o membro e para quem deixou a sessão sem sair do perímetro, voltando a `livre` depois da saída física. A decisão agregada não atribui o veto a uma causa individual. O perfil isolado permaneceu bloqueado para crédito de campo durante todo o ensaio. O Pulso foi recusado e não houve recibos ou reservas. A primeira versão do teste esperava a nomenclatura anterior do provedor. A repetição conferiu os cinco estados e a ausência de efeitos no banco sem mudar a regra de proteção.

## Carga e progressão

Na medição dos GameTests de Fabric, o p95 do tick foi de 0,2132 ms sem marcas, 0,1863 ms com uma e 0,1893 ms com cem. Nenhuma amostra passou de 50 ms. Esse microcenário mede as marcas de habilidade no servidor de testes. Não representa o custo dos mods e das batalhas do BigMon.

A ferramenta existente `tools/LedgerProbe.java` executou as mesmas quatro variantes de índice no código-base e no candidato. Houve 40 amostras por combinação. Todos os índices conservaram as decisões em cada execução. A tabela usa o índice parcial de produção, variante 3, e apresenta a mediana e o percentil 95 em milissegundos.

| Histórico | Jogadores | Antes p50 / p95 | Agora p50 / p95 |
|---|---:|---:|---:|
| 1.000 | 1 | 12,93 / 15,82 | 3,89 / 6,24 |
| 1.000 | 101 | 9,28 / 13,68 | 4,44 / 11,99 |
| 50.000 | 1 | 4,27 / 8,87 | 5,49 / 11,42 |
| 50.000 | 101 | 3,50 / 4,00 | 3,96 / 8,51 |

A latência de cauda aumentou com 50 mil registros nessa rodada. As medições incluem agendamento, abertura da conexão e escrita. O host estava compartilhado. O gerador usa raízes sintéticas das quatro skills originais e não mede o custo específico de cada encontro, da entrega pendente de uma bola ou do tick do servidor. A [rodada no pacote completo](HOMOLOGACAO-BIGMON.md) mediu consultas de diário e eclosões sob carga com um cliente. Antes de ampliar o piloto, medir a concorrência com vários jogadores.

Cenários do [simulador de ritmo](../../tools/pokemon-pace.py) com uma hora por dia, sem bônus externos e atividades distribuídas conforme o script. Os níveis estão em dias de atividade. Trata-se de uma comparação de regras, sem estimar o comportamento dos jogadores.

| Cenário | XP na primeira hora | Nível 5 | 10 | 30 | 50 |
|---|---:|---:|---:|---:|---:|
| Seis capturas variadas | 72 | 2 | 6 | 35 | 86 |
| Trinta capturas em seis espécies | 288 | 1 | 2 | 9 | 22 |
| Vinte pescarias em quatro espécies | 160 | 1 | 3 | 16 | 39 |
| Três evoluções no mesmo caminho | 84 | 2 | 6 | 35 | 86 |
| Uma dupla por dia | 30 | 5 | 14 | 84 | 206 |
| Três duplas por dia | 90 | 2 | 5 | 28 | 69 |
| Quatro lotes de cinco ovos | 80 | 2 | 6 | 32 | 78 |

Para vinte ovos em quatro lotes, elevar apenas a cota por espécie para cinco manteve 80 XP. Elevar apenas a janela para cinco ganhos por minuto resultou em 120 XP. Com eclosões espaçadas os valores foram 120 na regra atual e 160 aumentando só a cota. Nenhuma das duas alterações foi habilitada.

## Reproduzir

Use `bash tools/gametest.sh --measure --offline` e `bash tools/gametest.sh neoforge --offline`. Para a integração com cliente, compile o artefato de laboratório substituindo a versão do [comando de montagem](README.md) por `0.1.0-field-lab` e removendo `-PpublicTestBuild=true`. O código de ensaio em `fabric/src/fieldtest` é excluído dos artefatos de distribuição.

O coordenador `tools/pokemon-lab.sh` recebe o JAR, o runtime Fabric com `classpath.txt`, a pasta de mods e opções do cenário. Para clientes, o auxiliar offline local fornece `client_command` e recursos compatíveis. O coordenador usa apenas a interface de loopback e guarda logs e imagens em `build/field-results.*`. Ele verifica os arquivos abertos antes de remover a árvore descartável.

```bash
bash tools/pokemon-lab.sh "$JAR" "$RUNTIME" "$MODS" --case without --case complements
bash tools/pokemon-lab.sh "$JAR" "$RUNTIME" "$MODS" --client-helper "$HELPER" --case minimal --capture-only --expansion
bash tools/pokemon-lab.sh "$JAR" "$RUNTIME" "$MODS" --client-helper "$HELPER" --case minimal --capture-only --natural --species pikachu
bash tools/pokemon-lab.sh "$JAR" "$RUNTIME" "$MODS" --client-helper "$HELPER" --case minimal --natural --cross --species eevee --properties shiny=yes
bash tools/pokemon-lab.sh "$JAR" "$RUNTIME" "$MODS" --client-helper "$HELPER" --case minimal --natural --capture-only --benefits --water-route --pulse --effects-only
bash tools/pokemon-lab.sh "$JAR" "$RUNTIME" "$MODS" --client-helper "$HELPER" --case minimal --natural --capture-only --battle --battle-only --benefits
bash tools/pokemon-lab.sh "$JAR" "$RUNTIME" "$MODS" --client-helper "$HELPER" --case minimal --natural --capture-only --battle --battle-only --ball-battle
bash tools/pokemon-lab.sh "$JAR" "$RUNTIME" "$MODS" --client-helper "$HELPER" --case safari --safari-jar "$SAFARI_010"
bash tools/pokemon-lab.sh "$JAR" "$RUNTIME" "$MODS" --client-helper "$HELPER" --case instances --instances-jars "$INSTANCES" "$EXAMPLE"
bash tools/pokemon-rollback.sh "$ANTERIOR" "$CANDIDATO" "$SQLITE_JDBC" "$SLF4J_API"
```

No perfil com provedores, use `--case field --field-config docs/pokemon/pokemon.properties` com o JAR público. Repita `--protected-jar` para cada provedor e dependência de servidor, exceto os já listados em `core` e `complements` no coordenador. A pasta de bibliotecas offline de LuckPerms precisa estar disponível em `$MODS/luckperms/libs`. Para testar com um cliente, acrescente `--natural --capture-only --client-helper "$HELPER"`, repita `--field-client-jar` para cada dependência do cliente e use a versão cliente do Addons.

A repetição dos testes de persistência usa um servidor MySQL descartável em rede privada e o cache local do Gradle.

```bash
/home/pedro/.local/bin/codex-minecraft --leve -- env GRADLE_USER_HOME="$HOME/.gradle" \
  JAVA_TOOL_OPTIONS="-Duser.home=$HOME" unshare --user --map-root-user --net \
  bash -ec 'ip link set lo up && exec python3 -B tools/pokemon-mysql-regression.py'
```

Em batalha, o coordenador registra os quadros no Xvfb privado. As ações manuais usam arquivos locais `battle-N.input` com as coordenadas do controle visível naquele quadro. No cenário `--ball-battle`, depois de clicar em Capturar e conferir a orientação do jogo, a instrução `throw` no arquivo do próximo quadro seleciona o segundo espaço e lança a bola. A validação de sessão, processo, autorização do display e limites de tela ocorre antes da entrada.

## Limites de homologação

A [rodada com o modpack completo](HOMOLOGACAO-BIGMON.md) registra a cobertura dos cenários pendentes e diferencia os estados simulados das interações no cliente. A validação do catálogo e dos recibos não cobre a captura manual de cada espécie, de cada forma ou de todas as expansões de terceiros. Uma proteção desconhecida impede o crédito. A [ativação de 31/12](HOMOLOGACAO-BIGMON.md#ativação-em-produção-em-31122026) usou o candidato 4.
