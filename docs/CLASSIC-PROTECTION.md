# Proteção das habilidades clássicas no laboratório

O servidor consulta a posição do jogador e o alvo da ação antes de conceder benefícios do BigBangSkills. A extensão Pokémon pode continuar em `mode=off`. Este controle não altera o dano, a queda de itens ou a proteção nativa do jogo. O provedor do evento continua responsável pelas regras do mundo.

## Configuração

O arquivo opcional `config/bigbangskills/classic-protection.properties` é lido ao iniciar o servidor. Exemplo para um ensaio que exige o torneio 1.1.0 e Raid Dens 0.14.7+1.21.1 instalados, com a arena já configurada.

```properties
required=bigbang_tournaments,cobblemonraiddens
dimensions=
regions=
```

- Sem arquivo o servidor consulta os provedores de atividade reconhecidos que estiverem instalados. Uma ausência só é um erro se declarada obrigatória. Use `required` no ensaio de falha por remoção do provedor. A opção exige que o torneio tenha as duas posições e a tribuna definidas. Sem esse requisito o controle protege as posições existentes, inclusive durante a montagem.
- `dimensions` aceita IDs completos de dimensões separados por vírgula. Por exemplo, `lab:partidas,lab:treino`. Não coloque a dimensão comum da arena nessa lista para bloquear apenas parte dela.
- `regions` aceita IDs cadastrados no BigBangRegions 1.2.0 separados por vírgula. Cada ID é obrigatório se listado. O servidor consulta a geometria atual por ID, inclusive em sobreposições. Uma região não cadastrada, um cache indisponível ou uma consulta com erro impedem autorização. Não há integração automática com claims FTB. A simples presença do BigBangRegions sem IDs não ativa essa regra.
- Configuração malformada, provedor obrigatório ausente ou versão incompatível impedem ganhos e efeitos clássicos. Corrija o arquivo ou a versão no laboratório e repita a inicialização. Erros durante consultas recusam a ação e a próxima avaliação tenta novamente, sem reutilizar autorizações. Os registros do servidor identificam o problema inicial.
- A negação de uma ação não remove ganhos válidos anteriores. A leitura do perfil, a administração explícita e a recuperação de recibos de XP já aceitos seguem separadas.

## Limites de cobertura

Os centros da arena seguem o raio 3D inclusivo definido pelo proprietário do torneio. A tribuna usa o maior entre 24 blocos e seis vezes o raio. O controle também consulta partida e trava de equipe. Um jogador fora da arena não pode receber benefícios ao atacar um alvo dentro dela. A entrada encerra a duração ativa das habilidades no próximo tick sem reduzir sua recarga. Os efeitos já aplicados pelo Minecraft não são removidos indiscriminadamente. As posições de blocos usam o centro do bloco para a distância até a arena.

O modo clássico verifica fila, participação e dimensão da raid. Para Minecraft 1.21.1 aceita somente Raid Dens 0.14.6+1.21.1 e 0.14.7+1.21.1. Os pares de referência no Fabric usam Asymmetric Battles 1.5.5 e 1.5.6, respectivamente. Outras versões de Raid Dens instaladas mantêm o veto por estado desconhecido. Com RCT, a leitura da batalha do participante é conservadora e inclui batalhas comuns. Não há inscrição em eventos Pokémon. Big Bang Instances usa a API 1 para sessão, observação e limites. Em Safári, Dungeon, Gyms e inventário temporário só há veto para sinais positivos disponíveis nas APIs verificadas. Não há prova geral de visitantes, saídas, prontidão ou áreas personalizadas. Mantenha esses cenários fora do piloto até confirmar os contratos. Complete a cobertura física com IDs de regiões ou dimensões validados. Um perímetro ausente não pode ser inferido a partir de claims.

## Verificação independente

Os dois projetos Gradle compilam também `platform/src/main/java`. Em uma compilação direta inclua esse diretório e os novos arquivos de mixin. O acesso de leitura a `ItemCombinerMenu.access` é necessário para identificar a posição da bigorna. Confira no carregamento real a aplicação do accessor e dos mixins existentes. Não há nova injeção de evento nesse menu.

- Execute a suíte comum e os testes de persistência em bancos descartáveis.
- Execute `python3 tools/test-classic-protection.py "$TOURNAMENT_JAR" "$REGION_BOUNDS_JAVA"` com o JAR Fabric de torneio 1.1.0 e RegionBounds.java do BigBangRegions 9961c1b. O roteiro verifica os hashes e compila o controle real com modelos de geometria reais e serviços simulados. Ele não inicia Minecraft.
- Execute `python3 tools/test-loader-guards.py` e `python3 tools/test-blast-world.py`.
- Na instância descartável com Pokémon desligado e sem chaves, compare o saldo e os recibos antes e depois de dois golpes de 7 e 3 em alvo de 10 HP. Alterne posição 1, posição 2, tribuna, borda, alvo de outro lado da borda, partida, saída ainda travada, saída liberada e reconexão. Espere zero ganho nas áreas vetadas e dois recibos somando 10 XP no controle comum. Verifique bloqueio de habilidades, efeitos secundários, pesca, fornalha e bigorna. Repita com o provedor obrigatório indisponível. Não aprove o piloto compartilhado até repetir os ensaios em jogo.
