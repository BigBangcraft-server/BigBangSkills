# BigBangSkills · evolução e homologação Retro

27/12/2026 · [Planejamento aprovado](https://chatgpt.com/space/page_2485a7b7e2c88191803dd6317f103944) · [Auditoria](../README.md) · [Controle e otimização dos blocos](../fase-1/README.md)

**Decisão de 8C — manter em homologação.** O XP acumulado é preservado. O nível, o poder e os benefícios mudam. Os testes locais cobrem a migração e as regras principais. Ainda faltam os tempos de iniciantes no pacote, os limites de economia e parte da cobertura de integrações. A versão de laboratório não foi implantada.

> **Atualização de 27/12** · Consulte a [terceira rodada](RETRO-3.md) para as lanças, a licença concedida pela pesquisadora e o novo retorno. A [segunda rodada](RETRO-2.md) registra o teste com dois clientes, as medições e a recuperação de Fundição. Os resultados e hashes abaixo são o histórico do `retro.1`.

## Decisão por fase na primeira rodada

| Fase | Aceite alcançado | Pendência que limita a conclusão |
|---|---|---|
| 1 · Referências | 1A e 1B mediram o código anterior e fixaram recompensas e vetos nos dois loaders. | Comparar novamente se a composição mudar. |
| 2 · Desempenho | 2A, 2B e 2C passaram nos controles de integridade e carga locais. | O disco do destino e o tamanho do mundo afetam o custo da persistência. |
| 3 · Arquitetura | 3A a 3C passaram nos cenários comuns de combate e coleta. | Novos eventos de cada loader continuam exigindo validação da ordem e dos cancelamentos. |
| 4 · Retro | 4A a 4C passaram na curva, nas tabelas e nas cópias dos dois bancos. | A prévia de saldos reais e a revisão de configurações personalizadas pertencem à futura janela. |
| 5 · Ritmo | 5A verificou os controles. 5B validou a aplicação única do fator e conservou 1×. | Falta evidência de ritmo em rotas reais de iniciantes. A meta de tempo permanece sem aprovação. |
| 6 · Mecânicas | 6A a 6E passaram nos controles indicados. 6F mapeou o catálogo completo. | A matriz separa efeitos testados por família dos casos que ainda precisam de prova direta. |
| 7 · Dados | 7A, 7B e 7C passaram em recuperação, ordenação e integridade de créditos. | Medir a fila sob a concorrência do servidor completo e o custo de criação do índice na cópia de destino. |
| 8 · Montagem | 8A e 8B têm evidências de cliente e servidor. A decisão de 8C é manter em homologação. | O resultado parcial de 5B impede recomendar a liberação pública. |

## Escopo e controles

- Base local `9824794` na branch existente. O candidato incorpora as mudanças de contrato de `ad6c0a5` em `ResearchCoverage`, `VitrinePack` e `FieldPackTest` e reconhece a versão interna `0.1.0-hml.26-retro.1`. A composição anterior usa Skills `0.1.0-hml.26-porto-menu.3`. O histórico Git continua separado.
- Referência de comportamento [mcMMO ad8444c2](https://github.com/mcMMO-Dev/mcMMO/tree/ad8444c2f394ee97c510acdfc7b23623885b071c). Comparação dos requisitos e das mecânicas. A economia pode divergir. Minecraft 1.21.1, Java 21, Gradle 9.5.1, Fabric e NeoForge em processos separados. HML26 usa Fabric Loader 0.20.1. Veja os loaders clássicos no controle.
- Build em cópia do código com MySQL descartável em rede privada. A tarefa `test --rerun build` com os parâmetros de HML26 da seção 8B passou com **314 testes, zero falhas e zero ignorados**. API 1, common 198, persistence-sql 80 e Fabric 35. `python3 tools/test-loader-guards.py` passou em 63 verificações de estrutura. `tools/test-classic-broad.sh` conferiu as 19 clássicas em um perfil com restrições. O perfil desse teste é independente da configuração de HML26.
- As medições locais usam máquina compartilhada. O número de amostras, o armazenamento e o nível de concorrência variam por ensaio. Os intervalos de uma rodada não expressam capacidade de produção.

## 1A, 1B e 2A, 2B · blocos

**Aprovados nos controles locais.** A [fase 1](../fase-1/README.md) preserva as referências anteriores à mudança de economia. A mediana das medianas para 100 novas marcas em 5 mil seções passou de 36,4818 para 0,1459 ms, abaixo da meta de 2 ms. A contagem incremental e a escrita agrupada preservam formato e marcador de falha. O teste de explosão do NeoForge mantém a marca quando a remoção final é incerta. No retorno, conservar os arquivos atuais e a indicação de índice incompleto.

## 2C · custo e durabilidade das recargas

**Aprovado no laboratório clássico.** `CooldownFile` lê BBC1, valida a integridade e passa a anexar registros BBC2 com CRC e sincronização no disco. O primeiro registro é uma fotografia completa. O limite de compactação das alterações é 512 KiB. Um arquivo truncado ou uma falha ao persistir impede novas ativações. `CooldownRestartTest` e `AntiExploitAbilityTest` exercitam retomada, falha e concorrência. Conservar o arquivo completo e exportar os prazos atuais antes de voltar de versão.

[36 séries de recarga](recargas.csv) com 5 aquecimentos e 100 amostras por combinação de 10, 500 ou 1.500 registros e 1, 5 ou 20 ativações. Cada amostra de ativação mede o conjunto de solicitações do tick. O cenário de 1.500 registros e 20 ativações produziu os valores abaixo.

| Loader | Tick p95 antes → depois | Tick p99 antes → depois | Ticks acima de 50 ms antes → depois |
|---|---:|---:|---:|
| Fabric | 54,629 → 20,968 ms | 58,920 → 24,625 ms | 45 → 0 |
| NeoForge | 74,077 → 20,414 ms | 82,087 → 20,943 ms | 100 → 0 |

## 3A a 3C · arquitetura

**Aprovada nos cenários medidos.** `CombatSkillEngine` recebe alvo, origem e disparo normalizados. `CombatReceipt` liquida uma vez após a perda de vida. `BlockBreakAction` separa origem e atividade. `BlockBreakEffect` transporta os sorteios sem modificar o mundo. `CombatEffects` e `AbilityActivation` em platform conferem autorização no momento da aplicação. Fabric e NeoForge conservam a ordem própria dos eventos, incluindo o golpe letal. A extensão Cobblemon permanece em Fabric. Não há imports de Minecraft ou JDBC no módulo common. Reverter uma extração requer restaurar os consumidores correspondentes. A redução de código repetido não foi contabilizada como ganho de CPU.

## 4A a 4C · escala e transição

**Aprovadas em cópias SQLite e MySQL.** [Regras, prévia e comandos de retorno](../../../XP_SYSTEM.md). A escala Retro começa em zero. Com `level_cap=0`, o nível 1.001 aumenta o poder em um. As duas derivadas usam a média inteira dos pais. A curva usa aritmética inteira e uma raiz quadrada. Os casos de fronteira incluem frações de 0,0001. As tabelas sem marca de escala recebem tradução dos padrões antigos em memória. Valores personalizados precisam de revisão, em especial quando coincidem com um padrão antigo.

| Etapa na mesma cópia | XP de Espadas | Nível | Revisão |
|---|---:|---:|---:|
| Standard com crédito pendente | 57.200 | 5 | 1 |
| Recuperação Retro | 57.200 | 40 | 1 |
| Retorno Standard | 57.200 | 5 | 1 |
| Nova leitura Retro | 57.200 | 40 | 1 |
| Ganho posterior legítimo | 57.240 | 40 | 2 |

A prévia de um perfil com XP só em Espadas passou de poder 21 para 40. Há 800 XP no nível e faltam 18.300 XP para recuperar Golpes Serrilhados. A recarga iniciada antes da interrupção conserva o vencimento. A simulação reclassifica a mesma cópia. Os dois motores foram reabertos depois da interrupção forçada. Nenhuma compensação de XP foi aplicada.

## 5A e 5B · ritmo de Espadas

**Fator implementado e testado. Meta de tempo pendente.** [57 projeções por atividade](ritmos-retro.csv) e [controle com 20, 45 e 90 zumbis por hora](espadas.csv). O marco de 75.500 XP em 30 a 60 minutos exige 75.500 a 151.000 XP/h. Com 45 zumbis naturais de 20 de vida por hora, 1× rende 1.800 XP/h. Mesmo 10× exige 189 zumbis, ou 252 min. O ponto médio teórico nessa rota seria 55,93×. Uma rota com o dobro de encontros reduziria esse valor pela metade. A amostra simulada não sustenta aplicar esse fator a todas as armas. O padrão segue em 1×.

Para medir em campo, use o [modelo de coleta anônima](tentativas.csv) e inicie um perfil sem XP por tentativa. Conte o tempo procurando mobs e lutando, exclua pausas e outras atividades. Separe categorias de alvo, origens, arma, força de ataque e rota. Registre vida removida elegível e ganho final. Termine ao atingir o marco, ao concluir a janela ou ao desistir. Inclua os casos sem ganho. Use pseudônimos de rota, sem jogadores ou coordenadas. Se as quatro colunas opcionais estiverem presentes, preencha todas. Para uma rota com mais de uma categoria use um rótulo como `mista` e mantenha uma linha por tentativa. Nunca divida o tempo da mesma tentativa em várias conclusões.

```text
rota,arma,fator,minutos,encontros,vida_elegivel,xp_final,fim
controle,ferro,1,60,45,900,1800,limite
```

A linha é sintética. `python3 tools/ritmo-espadas.py tentativas.csv` calcula as medianas e os denominadores por rota, arma e fator. Os desfechos aceitos são `marco`, `limite` (ao menos 60 min) e `desistencia`. A mediana de tempo considera somente quem atingiu o marco. As colunas opcionais `perfil,origem,alvo,forca` devem ser acrescentadas em conjunto. Usar classes como `iniciante,natural,zumbi,cheia`. Os percentuais de conclusão até 60 minutos e entre 30 e 60 incluem desistências e tentativas sem XP no denominador. O controle com 40 minutos até o marco e uma desistência em 20 minutos resulta em 50% para ambos. A primeira rodada tinha quatro testes em `python3 tools/test-ritmo-espadas.py`. A segunda acrescentou dois casos e a opção `--por-perfil` para o CSV com todas as colunas. Repetir com iniciantes independentes, chefes, farms, mods, pets, projéteis, bônus e retornos decrescentes. Avaliar separadamente as outras armas. Na dúvida manter `experience.direct_pve_xp_multiplier=1`.

**Restrição de HML26.** A lista de 82 entradas de MobsBeGone inclui os zumbis e as vacas de referência. O laboratório com geração espontânea desligada não encontrou esses alvos depois de invocá-los. A simulação com zumbis serve para comparar fatores. A taxa de encontros naturais continua desconhecida. O servidor dessa cópia iniciou em Pacífico. Nesse modo o Larápio do Supplementaries também desapareceu. Como controle isolado em Normal com geração espontânea desligada, um Larápio invocado resistiu ao primeiro golpe de espada de ferro. A vida caiu de 24 para 18 e o saldo de Espadas passou de 75.620 para 75.626. O zumbi invocado novamente não permaneceu. Restauramos Pacífico. A medição demonstra o pagamento por dano de um mob de mod em condições controladas. Não há evidência de uma rota natural repetível nesse pacote que justifique um multiplicador global.

O tempo alvo diz respeito à primeira ativa de Espadas, que mudou de 5 Standard para 50 Retro. Não impusemos o mesmo prazo às demais skills.

## 6A a 6F · mecânicas

[81 habilidades e 19 skills](habilidades-retro.csv). A tabela foi atualizada em Retro 2 com o teste de cada efeito. Indica o efeito descrito, o grau Standard e o Retro, a configuração da cópia de laboratório, restrições, teste da família e próxima verificação. O teste da família não comprova individualmente cada efeito. Foram conferidos 347 requisitos em 75 tabelas e os seis mínimos locais de nível 1 sem tabela. `McMmoParityTest` verifica os limites de cada grau. A configuração copiada libera 78 de 81 entradas no catálogo. As três exceções são `knock_on_wood`, `leaf_blower` e `tree_feller`. Uma skill habilitada ainda exige posição, participante, alvo e item permitidos.

| Entrega | Comportamento e resultado | Pendente no pacote |
|---|---|---|
| 6A | Preparo por sessão, ferramenta e slot, válido antes de 80 ticks. Golpe aos 40 ticks no nível 50 inicia 3 s e recarga de 240 s. Comando e clique, baú, repetição e golpe letal cobertos. Detonação conserva o fluxo próprio. | Todas as combinações de morte, veto externo, teleporte, mãos e machado em uso misto. |
| 6B | Bônus temporário desde o primeiro incremento, retirada ao interromper. Terra com pá rende 40 ou 120 de base. Três sorteios adicionam cada tesouro apenas uma vez. Vizinho intacto e um desgaste extra no controle. | Cliques contínuos, Pressa e Eficiência em ferramentas de mods. |
| 6C | Teste determinístico de zero, um e dois itens extras, chave de triplo e Toque Suave. Veio Principal tem precedência. | Medir combinações de Fortuna e efeitos, tempo, itens e XP por minuto em clientes reais. |
| 6D | Distância desde a origem limitada a 50 blocos. Besta com força 1 paga 40, 65, 90 e 90 XP a 0, 25, 50 e 75 blocos. O arco mantém sua regra de força. | Tiro Múltiplo, ricochete e mudança de dimensão na montagem. |
| 6E | Veto de pagamento após teleporte mantém o rolamento treinado. Até oito posições por perfil, comparadas por dimensão por 200 ticks, sem publicar posições. A repetição fica só em observação. | Analisar parkour, equipamentos e risco letal. Não habilitar o filtro de laboratório por padrão. |
| 6F | Catálogo, recebimento inicial, combate, coleta, estações, inventário e derivadas exercitados por família. A primeira rodada usou um graveto mapeado. O Retro 3 usa duas armas registradas pelo mod de teste. A classificação respeita o mapeamento explícito e exclui a fruta `cobblemon:aspear_berry` confundida com uma lança na implementação anterior. | Identificar uma lança real no destino e confirmar os efeitos restantes por habilidade, inclusive vetos de terceiros. |

## 7A a 7C · dados

**7A aprovada na carga testada.** [Tempos por etapa](persistencia.csv). `-Dbigbangskills.measure=true` habilita os acumuladores de tempo. Há sobreposição entre medição de aceitação e diário, escrita e commit, lote e operações internas. Não somar as linhas. Com quatro perfis, dois lotes de 42 eventos por perfil e desconexões sequenciais, o pico foi de 168 pendências. SQLite esvaziou as rodadas em 1,590 e 0,977 s. MySQL em 4,532 e 3,357 s. O ensaio usa conexões diretas. O intervalo de gravação padrão é 30 s. A espera do executor foi pequena frente à escrita. Mantivemos a ordem e a confirmação por evento.

Nos dois motores, as duas leituras de recuperação encontraram os mesmos 336 recibos e 5.040 XP. A falha induzida após a primeira parcela de Fundição foi recuperada como 12,5 + 12,5, revisões 1 e 1, sem saldo próprio. A falha também cobriu confirmação SQL sem baixa do diário e fila cheia. Esses cenários usam o serviço de persistência compartilhado em JVM isolada. O teste de desconexão em jogo complementa a prova.

**7B aprovada para correção e compartilhamento.** [Resultados do ranking](ranking.csv). Quatro rodadas por combinação de 100, 1.000 e 5.000 perfis, com uma ou 17 skills. Cada rodada avança o relógio 31 s, abre 30 consultas e registra uma escrita concorrente em escopo separado. Na carga densa de 5.000 jogadores uma reconstrução usa 167 lotes de até 512 linhas. Os tempos foram 1.353, 1.024, 1.020 e 883 ms. A escrita levou de 10,3 a 34,1 ms. A consulta fria continua custosa. Mantivemos o compartilhamento existente por 30 s e a ordenação estável dos empates, sem uma segunda cópia integral. Falta medir o percentil de resposta com jogadores simultâneos na montagem completa.

[Repetição com 20 rodadas por grupo e modo de conexão](ranking-conexoes.csv). Em cada execução isolada, a JVM usou `-Xmx512m -XX:ActiveProcessorCount=3 -Dbigbangskills.measure=true -Dbigbangskills.rank.rounds=20`. O modo Pool usa `-Dbigbangskills.rank.pool=true` com a configuração SQLite do servidor e HikariCP 6.2.1. Direct usa uma conexão nova por lote. Os tempos incluem uma reconstrução para as 30 consultas. A verificação compara todas as posições gerais e individuais. A cópia de pendências mediu um conjunto vazio. A escrita é concorrente e seu tempo não deve ser somado ao da leitura.

| 5.000 perfis · 17 skills | Resposta p50 / p95 | SQL p50 | Fila acumulada p50 | Cálculo p50 | Ordenação p50 | Escrita p95 |
|---|---:|---:|---:|---:|---:|---:|
| Direct | 175,573 / 183,406 ms | 141,024 ms | 5,327 ms | 16,381 ms | 10,479 ms | 6,462 ms |
| Pool | 151,234 / 168,935 ms | 120,105 ms | 4,946 ms | 15,730 ms | 10,594 ms | 4,891 ms |

O p95 é a 19ª amostra em ordem crescente de 20. O servidor já usa o pool. Essa comparação caracteriza a influência do modo de conexão. As primeiras quatro rodadas foram executadas com outra carga no host e outros parâmetros de JVM. A diferença entre as séries não comprova ganho de código.

**7C aprovada no ensaio SQLite.** [Histórico Pokémon](historico-pokemon.csv). Variantes 0 sem alteração, 1 com índice parcial por tempo, 2 com índice adicional completo e 3 com XP incluído no índice parcial. Quatro trilhas, 40 transações por cenário e repetição dos eventos. A variante 3 conserva as decisões e mantém também o histórico de zero XP. O total considera somente os positivos porque o saldo gravado é não negativo.

| 50.000 ações | Mediana antes → depois | p95 antes → depois | Inserção antes → depois | Bytes antes → depois |
|---|---:|---:|---:|---:|
| Um perfil | 37,419 → 9,102 ms | 46,635 → 24,077 ms | 610 → 648 ms | 18.354.176 → 18.857.984 |
| 101 perfis | 7,380 → 5,151 ms | 11,325 → 7,019 ms | 1.159 → 1.014 ms | 18.669.568 → 19.173.376 |

Os tempos de inserção são de uma execução por variante. O custo de criação do índice na primeira abertura de um banco grande precisa ser medido antes da janela. O código anterior pode ler o mesmo histórico.

## 8A a 8C · interface, montagem e retorno

**8A.** A ficha e a consulta de recargas separam preparo, efeito e espera. O cálculo de duração vem de `SkillConfig.abilityDuration`. A consulta de Espadas mostra o XP para recuperar Golpes Serrilhados. Os GameTests verificam clique, consulta, atalhos, mensagens, ranking e fechamento de inventário. [Guia do painel](../../../MENU-SKILLS.md).

**8B.** A próxima montagem disponível é a composição local HML26 com Gyms 0.5.6, Essentials 1.0.2.6+build.1678 e Porto 0.8.22+porto.galeria.votes.5. Mantivemos o override de Jornada Mapa para Gyms 0.5.6 e a consulta de votação. O cliente conserva o Porto galeria47.lab1. Os 105 JARs de servidor e 92 do cliente foram inventariados em cópia privada, conferindo os sete provedores fixados e o complemento do cliente. Uma única cópia do Skills no servidor, nenhuma no cliente.

A primeira partida não chegou ao fim porque faltou a inicialização do banco de laboratório do Essentials. Depois de corrigir a preparação isolada, a segunda confirmou que uma compilação clássica sem manifesto de campo suspende as proteções e a extensão Pokémon. O candidato incompleto foi descartado. A verificação do Gradle agora rejeita esse empacotamento para a versão de homologação. O teste negativo de compilação deve falhar com a mensagem de dependências da HML26. O conjunto de JARs efetivamente testado deve ser identificado pelos hashes abaixo.

| Servidor | Candidato local | SHA-256 |
|---|---|---|
| Fabric HML26 | `bigbangskills-fabric-0.1.0-hml.26-retro.1.jar` | `1b8fc10fb9a53f982cfcc5a078dddceffca7e94e822229afd17c5c866487d2a1` |
| NeoForge clássico | `bigbangskills-neoforge-0.1.0-hml.26-retro.1.jar` | `061f203e24cd41d4938a467a50323cdfe65234d4d21bf851ac81fb0b537fedd7` |

Para reproduzir o pacote Fabric, indique em `COBBLEMON` o JAR 1.8.4+1.21.1 e em `KOTLIN` o kotlin-stdlib 2.5.0 da distribuição de teste. O marcador público pertence apenas ao candidato Fabric de homologação.

```sh
./gradlew --no-daemon -Pmod_version=0.1.0-hml.26-retro.1 \
  -Pfabric_loader_version=0.20.1 -Pfabric_api_version=0.116.19+1.21.1 \
  -PpublicTestBuild=true -PcobblemonJar="$COBBLEMON" -PcobblemonKotlinJar="$KOTLIN" \
  :fabric:remapJar :neoforge:jar :common:test :fabric:test
```

### Ensaio da montagem com clientes

O primeiro candidato com manifesto de campo (`b97c643d…`) foi **reprovado**. A exploração com dois clientes revelou uma recarga de Super Quebra de 240 s em uma área onde o Porto bloqueia a remoção. A pedra continuou inteira, a ferramenta não sofreu desgaste e Mineração permaneceu em 75.500 XP. O sinal CAMPO, usado para avaliar atividade Pokémon, não concede licença para construir. O Gyms verifica a licença no evento final. O Skills precisa verificá-la antes de conceder velocidade.

A correção consulta a licença atual no mundo principal para habilidades de bloco. Repete a verificação durante a aceleração, ao confirmar a quebra e antes da mineração explosiva. Preserva o combate autorizado e os vetos de conquista para Gyms 0.5.6. A verificação de contratos cobre 15 consultas de classes nos JARs, incluindo os dois métodos de conquista e `Port.restricted`.

O primeiro ensaio já confirmou a reconexão com 75.620 XP em Espadas. Houve uma queda no primeiro acesso por falta de chão na cópia, com 12.000 XP em Acrobacia. Desconsideramos essa queda para balanceamento e incluímos plataforma no ensaio seguinte. Na volta ao JAR anterior, quatro saldos, revisões e seis recibos de XP ficaram idênticos. A verificação compara a integridade do SQLite e os campos de progresso e recibos listados na seção de retorno. O extrato desses saldos expõe somente skill, saldo, revisão e contagem.

Uma repetição com o novo candidato foi interrompida com código 143 durante a carga do segundo cliente. O banco isolado passou pela verificação de integridade com 75.500 XP de Espadas na revisão 5. Guardamos o diagnóstico e descartamos a cópia. O motivo do sinal não foi confirmado.

#### Repetição com o JAR final

Em uma rede de teste isolada, o servidor carregou os 241 identificadores e versões esperados e ativou as verificações de atividade. Dois clientes completos passaram pelo Velocity. As contas, os saldos iniciais, a licença, as plataformas e as entidades são de laboratório. A janela tinha 960 × 640 pixels, com escala 2 no cliente principal e 1 no segundo. O início da Jornada levou um avatar para fora do piso preparado. Após o reaparecimento, reposicionamos os personagens e desativamos o dano de queda temporariamente na entrada do segundo. Restauramos as regras do mundo. Esse trecho não representa uma sessão natural de iniciante.

| Cenário | Resultado observado |
|---|---|
| Menu e inventário | Painel nas duas escalas, clique em Espadas, abertura do ranking e fechamento. Ao arrastar a espada para a grade, o cliente manteve o item e o servidor confirmou a mesma espada na mão. O lembrete de inicial do Cobblemon cobre parte do nome da habilidade na escala 2. A consulta textual continua disponível. |
| Prévia, sem prêmio de jogo | Após fixar o saldo em 0 e em 57.200 por comando, a consulta mostrou nível 0 e 40, faltando 75.500 e 18.300 para a ativa. O nível 50 foi preparado administrativamente para os testes de combate. |
| Espadas, dois clientes em sobrevivência | O comando executado como o jogador entrou em preparo e expirou sem recarga. O clique direito seguinte preparou a espada. Um golpe no segundo cliente mostrou +120 XP e a primeira posição com 75.620. A consulta de recargas exibiu o efeito em uso e depois 200 s de espera. O evento é PvP. |
| Integração de interface | Conferimos abertura de votação por `/vote` e `/votar`, Jornada por `/trilha` e consulta das quatro trilhas Pokémon. Sem emissão de prêmio ou voto externo. |
| Proteções sem licença | No Safári, o comando de Super Quebra foi vetado. No mundo principal, o Porto bloqueou a habilidade. O comando de verificação do servidor confirmou a pedra intacta. A picareta permaneceu sem desgaste. O ranking manteve 75.500 e a consulta indicou Super Quebra pronta. |

Inserimos a Licença de Explorador na cópia do perfil de laboratório com o cliente desconectado. Isto isola os dois estados da regra de construção e não comprova a sequência de missões para conquistar a licença.

**Reconexão e retomada.** O ranking voltou com 75.620 em Espadas e ainda havia 87 s de recarga. A execução recebeu outro sinal 143 antes da tentativa de quebra. O motivo permanece indeterminado. Após parar o banco auxiliar, verificamos a integridade do SQLite, o perfil de teste com a licença salva e o mesmo saldo de Espadas na revisão 6. Retomamos a mesma instalação com o lançador. Os hashes de todos os JARs de cliente e servidor e as versões carregadas coincidiram. O ranking após a retomada também apresentou 75.620. O prazo da espada já havia decorrido nesse momento.

| Controle com licença | Evidência na retomada |
|---|---|
| Mineração | A pedra deu lugar a ar. A picareta nova registrou 2 de desgaste e o XP passou de 75.500 para 75.515. A consulta posterior apontou 224 s de recarga. |
| Escavação | A terra deu lugar a ar. A pá nova registrou 2 de desgaste e o XP passou de 75.500 para 75.620. A consulta apontou 234 s de recarga. |
| Votação e combate | O resgate de teste permaneceu indisponível. O controle de Larápio em Normal registrou +6 XP em Espadas. A ficha e o ranking mostraram 75.626. |
| Fila | Havia três operações pendentes na primeira consulta após as quebras. A fila chegou a zero, com três gravações e zero falhas. O último golpe deixou uma operação pendente antes da desconexão. |

**Tempo de tick no pacote completo.** Em seis consultas de 100 ticks via `/tick query`, cada janela possui seu próprio p50, p95 e p99. Na janela que abrangeu a entrada e preparação da área, o servidor avisou que estava 6.121 ms atrasado. A amostra mostrou média 65,7 ms, p50 3,9 ms, p95 9,9 ms e p99 6.128,4 ms. Os cinco p99 seguintes ficaram em 12,2, 11,3, 18,2, 19,1 e 26,7 ms. O host era compartilhado e a rede do laboratório não dava acesso a serviços externos. A comparação controlada abaixo reproduziu o atraso nas duas versões. O resultado das cargas clássicas abaixo não elimina esse risco de entrada no pacote completo.

#### Investigação do atraso de entrada

Recriamos a instalação duas vezes. Os 92 JARs de cliente permaneceram idênticos. A única diferença entre os 105 JARs de servidor foi a versão do Skills. Um cliente por vez entrou via Velocity na mesma cópia inicial de mundo de cada ensaio. No primeiro preparo do monitor, o servidor rejeitou o comando com prefixo `minecraft:time`. Descartamos aquela série. Nas duas execuções válidas consultamos `difficulty` pelo console a cada 450 ms após a resposta anterior. O monitor lê a saída a cada 40 ms e coleta a pilha da thread principal com `jcmd Thread.print` se a espera ultrapassar 1 s. O custo do diagnóstico e da leitura está incluído na espera.

| Etapa | JAR anterior | Retro |
|---|---:|---:|
| Maior espera antes da entrada | 12.810,0 ms | 15.686,1 ms |
| Maior espera na entrada | 5.935,5 ms | 5.858,0 ms |
| Atraso de entrada registrado pelo servidor | 5.961 ms | 7.408 ms |
| Amostra na entrada | `ServerChunkCache.tickChunks` | `Journey.tick → Journey.sync → JourneyDiary.update` |

As três amostras da primeira espera de cada versão mostram a geração de estados do WorldEdit na inicialização. A medição de entrada começa ao observar o acesso no servidor e termina ao observar a conexão do chat de voz no cliente. A espera do comando e o atraso de tick medem intervalos diferentes. Os mapeamentos de Minecraft 1.21.1 identificam `class_3215.method_14161` como `ServerChunkCache.tickChunks`.

O atraso de entrada ocorre em ambas as versões. Nenhuma das duas pilhas de entrada capturou o Skills. Há uma amostra por versão durante o atraso, insuficiente para atribuir a pausa ou estimar uma diferença de desempenho entre versões. Para investigar, repetir com a rede e o mundo da montagem de homologação, coletar pausas de GC, carregamento de classes, espera de chunks, atividade de rede e perfil contínuo da thread. Os CSVs e extratos das pilhas estão em `entrada/antesLogin` e `entrada/retroLogin` no arquivo de evidências.

**Retorno da montagem.** O encerramento do candidato incluiu o último crédito de 6 XP. Havia quatro saldos e 12 recibos no laboratório. A exportação BBC2 para BBC1 preservou os dois vencimentos ainda ativos, idênticos nos segundos e nanossegundos. A recarga de Espadas já havia vencido. A comparação individual consta de `vencimentos.tsv` no pacote. O JAR de retorno é `0.1.0-hml.26-porto-menu.3` com SHA-256 `4b904a6e6c8aaaef09246fccc3b3bcac22651cdde928072f3e579a56c068311b`.

Depois de recolocar o leitor anterior, com as configurações da montagem anterior e uma única cópia do Skills, a extensão Pokémon ficou ativa. A consulta do ranking de Espadas retornou 75.626 XP. Na segunda parada a integridade do SQLite e a igualdade de todos os saldos, chaves de escopo, revisões, IDs de evento, habilidades e valores dos 12 recibos foram confirmadas. Não restauramos um banco antigo.

| Saldo do laboratório | XP Retro ao parar | XP após retorno | Revisão nas duas leituras |
|---|---:|---:|---:|
| Acrobacia | 12.000 | 12.000 | 1 |
| Escavação | 75.620 | 75.620 | 2 |
| Mineração | 75.515 | 75.515 | 2 |
| Espadas | 75.626 | 75.626 | 7 |

### Servidores clássicos com o código do candidato

[114 execuções de GameTests](gametests.csv), todas aprovadas. As seis séries combinam os loaders Fabric (`f`) e NeoForge (`n`) com os fatores 1× (`measure`), 3× (`three`) e 10× (`ten`). São os mesmos 19 cenários em cada série. O zumbi de controle confirmou 40, 120 e 400 XP respectivamente. A instrumentação de tick ficou ligada nas duas séries de 1×.

Os servidores de desenvolvimento executam os adaptadores compartilhados com Minecraft dedicado. O ensaio do pacote verifica separadamente o JAR Fabric remapeado. Os controles de carga usam 120 ticks por combinação e registram o tempo do tick inteiro, em ms. A amostra de 100 marcas usa o mesmo cenário instrumentado da fase 1. Os tempos incluem o restante do servidor de testes.

| Loader | Novas marcas | p50 | p95 | p99 | Acima de 50 ms |
|---|---:|---:|---:|---:|---:|
| Fabric | 0 | 0,1988 | 0,3327 | 0,5877 | 0 |
| Fabric | 1 | 0,2145 | 0,2555 | 0,2796 | 0 |
| Fabric | 100 | 0,2974 | 0,4893 | 0,9221 | 0 |
| NeoForge | 0 | 0,1672 | 0,2871 | 0,3851 | 0 |
| NeoForge | 1 | 0,1431 | 0,2240 | 0,2354 | 0 |
| NeoForge | 100 | 0,1626 | 0,2493 | 0,2921 | 0 |

### Cenários reproduzíveis

Os GameTests iniciam servidores dedicados descartáveis pelo lançador local e gravam os XMLs em `build/skills-lab.*-results` de cada loader. Rode uma vez com `loader=()` e outra com `loader=(neoforge)` em Bash.

```sh
loader=()
tools/gametest.sh "${loader[@]}" --measure --offline
tools/gametest.sh "${loader[@]}" --pve3 --offline
tools/gametest.sh "${loader[@]}" --pve10 --offline
tools/gametest.sh "${loader[@]}" --cooldowns --offline
python3 tools/test-loader-guards.py
python3 tools/test-ritmo-espadas.py
bash tools/test-classic-broad.sh
```

A prova de recuperação usa `bash tools/test-runtime-crash.sh` com classes de api, common, persistence-sql, recursos e drivers no CLASSPATH. A variante MySQL exige base vazia exclusiva, namespace de rede só com loopback e a proteção de banco descartável do script. `RankingProbe` e `LedgerProbe` usam os mesmos drivers, as classes dos respectivos módulos e `-Dbigbangskills.measure=true`. Para a matriz, execute `bash tools/audit.sh SAIDA COPIA_DA_CONFIG` depois de compilar o núcleo. O carregador pode completar os arquivos da cópia. As anotações de cobertura em `habilidades-retro.csv` são revisão da saída do auditor.

### Retorno em futura janela autorizada

1. Interromper novos ganhos, aguardar a fila, conferir o estado do banco e guardar JARs, manifestos, configurações, saldo por escopo, revisões, diário de XP, recargas, índice de blocos e arquivo Pokémon. Verificar a cópia antes da troca. Manter os marcadores de falha existentes.
2. Reconciliar eventos pendentes no conjunto compatível. Interromper a troca se houver crédito extra, diferença de XP, revisão inesperada, recarga perdida, falha de integridade ou incompatibilidade do pacote. Não usar uma cópia antiga do saldo para apagar ganhos recentes.
3. Para voltar ao leitor anterior, exportar as recargas em vigor com [Retro.java](../../../../tools/Retro.java). Verificar o arquivo de saída. Restaurar o JAR compatível, as tabelas e o esquema de configuração anterior. O seletor Standard no JAR novo serve somente para ensaiar a escala.
4. Conferir a inicialização, provedores, situação da fila, XP, derivações, classificação e um ganho legítimo após reconexão em cópia. A cada mudança de manifesto ou cliente, repetir a prova da montagem. Acompanhar tempos de tick, espera por SQL e saldos na eventual janela autorizada.
5. Comunicar que o XP permanece, que o nível será recalculado e que algumas habilidades precisarão ser recuperadas. A versão segue fora do servidor de produção. Não publicar como disponível.
