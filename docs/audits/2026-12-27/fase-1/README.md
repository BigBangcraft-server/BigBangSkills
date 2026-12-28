# Fase 1 · Referência e proteção de XP

27/12/2026 · [Auditoria](../README.md) · [Planejamento por entrega](https://chatgpt.com/space/page_2485a7b7e2c88191803dd6317f103944)

**Resultado local.** A meta de 2 ms para 100 novas marcas em memória foi atendida nas três execuções com 5 mil seções. A mediana das três medianas caiu de **36,4818 ms para 0,1459 ms**. As entregas 2A e 2B mantêm a fórmula de XP, a curva clássica, o formato do índice e as regras de bloqueio. Retro e preparação de ativas continuam no roteiro.

## Referência de 1A

- Base `9824794e47cb75ee05c3f376ab92cd7031b8a93e` em `master`. O acompanhamento é da próxima montagem confirmada. O registro de Ruínas menciona HML22, o código local contém HML24 e a referência local de `origin/master` chegou a `ea4c1e1`, com três commits exclusivos do catálogo HML26. Esses commits não foram integrados ao controle. Sem manifesto integral confirmado, o resultado cobre apenas as montagens clássicas de laboratório. Nenhum servidor de produção foi alterado.
- Minecraft 1.21.1, Fabric Loader 0.16.14 e Fabric API 0.116.14+1.21.1, NeoForge 21.1.176. Java Temurin 21.0.10+7, Gradle 9.5.1, Ryzen 7 5700X, ext4. GameTests em mundos novos, SQLite local, conexão em memória, jogador em Survival, mapeamento de lança exclusivo de teste. O laboratório de cada loader usa o lançador no modo leve, com limite total de 4 GiB.
- Arquivo de referência `bigbangskills-analise-9824794.zip` com SHA-256 `2054b1be100066dffd1e18ccd7c8b145585b135a23b011b0064c2f40fb33f1d8`. Conferidos os três JARs da base contra o manifesto do ensaio. A soma de controle foi **516512** nas nove execuções. As saídas de recompensas e duplicação de código coincidiram byte a byte com o arquivo original.
- Com os padrões do código, as 57 linhas de [ritmo](../ritmos.csv) coincidiram e a [matriz](../habilidades.csv) diferiu em 81 campos de PvP e 13 de disponibilidade. Para reproduzir as duas tabelas, geramos um perfil descartável com `bash tools/audit.sh SAIDA CONFIG`, desligamos `skill.*.pvp`, `experience.pvp_rewards` e `fishing.drops_enabled`, zeramos `acrobatics.dodge_chance_max` e `combat.unarmed.arrow_deflect_max_percent` e repetimos o comando. As duas saídas coincidiram integralmente. Isso reproduz os CSVs e não certifica a configuração atual de Ruínas. Os GameTests usam os padrões clássicos com tesouros aleatórios da pesca desligados somente no laboratório. O ensaio Java usa os padrões da biblioteca.

## Contratos de 1B

| Caso | Resultado exigido |
|---|---|
| Espada, zumbi natural com 20 de vida | 40 XP no golpe letal. Na prova fracionária, 10,5 + 29,5. Uma nova liquidação do mesmo golpe rende zero. |
| Combate negado | Sem crédito no cancelamento, perda nula de vida, suporte de armadura, dano sintético sem origem válida e quatro origens de zumbi bloqueadas. |
| Saída e retorno | O primeiro jogador se desconecta pelo manipulador do servidor. O teste aguarda a saída do perfil da memória. Uma nova conexão com o mesmo UUID carrega 40 XP. |
| Projéteis e queda | A 20 blocos, arco paga 60 XP e besta 40. Espadas permanece em zero. Queda de 8 blocos paga 3.000 XP. |
| Coleta | Terra natural com pá rende 40 XP, inclusive com a Broca Giga na prova do núcleo. Repetir a quebra na posição vazia mantém 40. Cancelamento, colocação e origem incerta não pagam. |
| Minério | Diamante colocado rende zero. Um minério natural no mesmo lugar após remoção confirmada rende 2.400. |
| Água, pistão e explosão | A marca acompanha o líquido e o empurrão. Fabric limpa a remoção confirmada após explosão. NeoForge conserva a marca incerta quando só observa a lista anterior à remoção. A diferença já existia e foi caracterizada. |
| Classificação | Aguardar a mensagem recebida para a primeira consulta. Usar um lote próprio para que ajustes administrativos dos demais testes não invalidem o cache entre consultas. |

## 2A · Contador de posições

[BlockProvenanceService](../../../../common/src/main/java/com/bigbangcraft/bigbangskills/common/antiexploit/BlockProvenanceService.java) atualiza contador e revisão sob o mesmo monitor. Marcar um bit presente e limpar um bit ausente não criam uma revisão. A união com os dados carregados faz uma recontagem única, incluindo sobreposições. Saturação e falha de escrita preservam a recusa de crédito e o marcador `.incomplete`.

[Ensaio Java completo](java.csv) · 5 aquecimentos e 31 amostras por escala de marcação em cada JVM, `-Xms128m -Xmx480m -XX:ActiveProcessorCount=2`. As marcas são adicionadas a 100 seções existentes e removidas fora do cronômetro. A mediana histórica de referência era 27,6034 ms.

| Variante com 5 mil seções | Medianas das três JVMs em ms | p95 em ms, mesma ordem |
|---|---|---|
| Base, `base` | 53,0300 · 36,4818 · 31,6669 | 368,7111 · 42,6925 · 39,3277 |
| Só contador, `after` | 0,2185 · 0,0860 · 0,1060 | 0,2866 · 0,1708 · 0,1501 |
| Contador e escrita agrupada, `final` | 0,1459 · 0,2827 · 0,1291 | 0,2617 · 0,3361 · 0,1553 |

O host era compartilhado e houve sobreposição parcial com outros processos locais. A dispersão entre controles, especialmente na primeira JVM, impede atribuir pequenas diferenças ao código. A queda na marcação já ocorre com o contador isolado. Recargas de 500 registros variaram de 2,64 a 9,04 ms entre medianas da base. Para 5 mil perfis, o ranking levou de 576 a 1.057 ms, com cinco amostras por execução. Esses dois caminhos continuam sem otimização nesta entrega.

## Tempo de tick nos dois loaders

O cenário [BlockIndexScenario](../../../../platform/src/gametest/java/com/bigbangcraft/bigbangskills/platform/BlockIndexScenario.java) roda em lote separado na thread do servidor. Preenche 5 mil seções de um índice independente em memória e mede séries de 0, 1 e 100 marcas por tick, seguidas pela remoção. Em cada carga descarta 20 aquecimentos e guarda 120 ticks completos. Lê a duração nativa do tick anterior e valida o número do tick. O relógio das operações exclui as remoções. O tick inclui remoções e o restante do processamento do servidor. Os percentis usam o valor de ordem `ceil(n × p)`.

[Resultados por carga](ticks.csv) · Valores em ms para a rajada de 100 marcas. As linhas de controle usam o módulo `common` de `9824794` recompilado fora das fontes de trabalho, com o SHA-256 original verificado e os mesmos 16 cenários da versão final.

| Servidor e série | Tick p50 | Tick p95 | Tick p99 | Ticks > 50 ms | Marcar p50 | Bytes p50 |
|---|---:|---:|---:|---:|---:|---:|
| Fabric `fref` | 34,774 | 40,569 | 46,723 | 0 | 34,178 | 26400 |
| Fabric `ffinal3` | 0,242 | 0,376 | 0,425 | 0 | 0,049 | 6400 |
| Fabric `ffinal4` | 0,262 | 0,379 | 0,456 | 0 | 0,051 | 6400 |
| NeoForge `nref` | 29,181 | 34,340 | 39,258 | 0 | 28,671 | 30400 |
| NeoForge `nfinal3` | 0,189 | 0,262 | 0,293 | 0 | 0,028 | 6400 |
| NeoForge `nfinal4` | 0,251 | 0,421 | 0,530 | 0 | 0,045 | 6400 |

**Leitura dos dados.** As séries com prefixo `f` usam Fabric e as com `n` usam NeoForge. `ref` identifica o controle final, `final3` e `final4` são as duas repetições com a mudança. `tick1` mede a sobrecarga com verificação de tamanho em cada tick, `tick2` e `tick4` são controles anteriores com a verificação no aquecimento e `opt1` e `opt2` isolam o contador. Estes últimos grupos são diagnósticos anteriores ao fechamento da suíte. A comparação principal usa apenas os 16 cenários estabilizados. Os números das séries identificam execuções e preservam as lacunas de tentativas descartadas.

Na versão final, a mediana do trabalho de um tick com o índice ocioso ficou entre 0,145 e 0,254 ms. A alocação mediana das 100 marcas e remoções foi 6.400 bytes. A fila de progresso permaneceu vazia nesse lote. Não houve pausa de GC registrada nas rajadas finais. Isso delimita o ganho do índice em memória. A medição com gravação é separada.

## 2B · Gravação e recuperação

O contador eliminou a varredura no caminho frequente. Com persistência, o primeiro chamador ainda copia as seções sob bloqueio e o gravador pode fazer outra cópia ao receber mudanças durante a primeira escrita. O diagnóstico indicou custo elevado na conclusão das gravações. A única mudança no gravador foi agrupar escritas primitivas em `BufferedOutputStream`, fechado antes da troca do arquivo temporário. Permanecem a cópia integral, o gravador único e o formato v1. A gravação normal permanece assíncrona. A marca de perda de integridade ainda pode exigir E/S síncrona em caso de falha. A troca do arquivo preserva as garantias anteriores de durabilidade.

[Resultados da sonda](indice.csv) em ms, com persistência, 5 aquecimentos e 31 rajadas medidas por execução. Todas as amostras geraram duas cópias e um arquivo final de 2.720.012 bytes. A coluna de espera mede quanto o programa de teste aguarda em `flushAsync` depois das marcas. Esse tempo pertence ao ensaio de encerramento da escrita.

| Código | Marcar p50 | Sob bloqueio p95 | Cópia no chamador p50 | Espera p50 | Espera p95 |
|---|---:|---:|---:|---:|---:|
| Base | 24,779 | 52,023 | 0,718 | 808,70 | 978,90 |
| Só contador | 0,999 | 3,606 | 0,891 | 832,49 | 934,87 |
| Protótipo com buffer | 0,946 | 2,960 | 0,861 | 16,27 | 19,34 |
| Final 1 | 1,141 | 4,062 | 1,038 | 19,76 | 30,23 |
| Final 2 | 0,923 | 2,827 | 0,833 | 16,48 | 21,78 |

O ganho repetido do buffer está na conclusão da escrita. O p95 sob bloqueio oscilou em torno do resultado do contador sozinho. A sonda soma o tempo dentro dos 100 bloqueios e registra em separado a espera para entrar, as cópias nas duas threads e o tamanho do arquivo. O custo dos relógios faz parte desse ensaio instrumentado. A decisão foi manter a cópia integral e voltar a medir sob carga contínua antes de aumentar a complexidade.

### Testes e reversão

- Com o código final, cada loader passou duas vezes nos 16 GameTests com coleta e uma vez sem coleta. O controle original também passou nos mesmos 16 casos. As execuções descartadas revelaram problemas de preparação do laboratório, como a segunda conexão criada cedo demais, a invalidação do ranking por outro cenário e o bônus aleatório de pesca. As correções ficaram restritas aos testes.
- `test --rerun build` passou com 303 testes, 0 falhas e 0 ignorados. Foram 1 na API, 187 em common, 35 em Fabric e 80 na persistência. O contrato MySQL usou 8.0.46 descartável em namespace de rede isolado. O módulo NeoForge é coberto pelos GameTests. As 60 verificações estruturais de `tools/test-loader-guards.py` passaram.
- [11 testes do índice](../../../../common/src/test/java/com/bigbangcraft/bigbangskills/common/BlockProvenanceServiceTest.java) cobrem também 20 mil operações contra um conjunto de referência, coordenadas negativas, mundos distintos, limite exato, sobreposição durante carga, gravação em curso, falha, reinício, limpeza redundante e bytes v1 conhecidos.
- Em cópias descartáveis, cada versão gravou três marcas, a outra leu e removeu uma, e a primeira reabriu o resultado. Os arquivos coincidiram byte a byte antes e depois da remoção. A validação de reabertura nos loaders cria duas instâncias do serviço dentro do mesmo processo de GameTest.
- Para reverter, parar o servidor de forma limpa, guardar os dados e o marcador de integridade juntos e restaurar a versão compatível da montagem. É possível reverter separadamente o buffer e a contagem sem migrar o arquivo. Não remover `.incomplete` para forçar a liberação do XP.

## Reprodução e limites

Na raiz do projeto com Java 21 e dependências disponíveis, executar em sequência. O comando de GameTests usa internamente `codex-minecraft --leve` antes do Gradle e cria uma pasta exclusiva a cada execução. Para uma passagem curta, omitir `--measure`.

```bash
./gradlew --offline --no-daemon --max-workers=3 test --rerun build
python3 tools/test-loader-guards.py
bash tools/provenance.sh
tools/gametest.sh --measure --offline
tools/gametest.sh neoforge --measure --offline
```

- Para o contrato MySQL, fornecer apenas um banco descartável em `BIGBANGSKILLS_MYSQL_JDBC_URL` e seus dados de teste. Sem essa variável, o contrato é ignorado. Usar o pacote da auditoria conforme seu `LEIA-ME.md` para repetir os demais ensaios Java. A [sonda de persistência](../../../../tools/provenance.sh) instrumenta uma cópia temporária e produz CSV em stdout.
- O [coordenador de GameTests](../../../../tools/gametest.sh) guarda relatório XML, logs e `ticks.csv` em `<loader>/build/skills-lab.*-results`. O mundo é descartado após verificar que não há arquivos em uso. A classe de medição e os pontos de entrada de GameTest ficam fora dos dois JARs distribuíveis.
- Os valores de tempo são de trabalho no GameTestServer, sem cliente externo, modpack completo, tráfego real ou cadência de produção. Os perfis, eventos e arquivos são sintéticos. O cenário sem marcas ainda paga o custo da coleta. O valor de GC é a variação dos contadores dos coletores da JVM, com resolução em ms. Os bytes alocados referem-se ao trecho medido na thread do servidor. A fila representa operações pendentes de progresso no instante da coleta.
- Para a próxima montagem, confirmar manifesto e hashes, repetir as mesmas cargas em mundos equivalentes, conferir as proteções externas e registrar a resposta visual em cliente real. A próxima investigação de desempenho é 2C, com persistência de recarga, rajadas de ativações e falhas antes e depois da confirmação. Não antecipar o efeito antes de a recarga ser confirmada.
