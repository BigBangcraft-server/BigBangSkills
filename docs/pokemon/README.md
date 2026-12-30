# Skills Pokémon de campo

A extensão é do servidor Fabric 1.21.1 com Cobblemon 1.8.4+1.21.1. Ela não instala telas, itens ou atributos no cliente. A montagem clássica sem Cobblemon e o NeoForge continuam independentes. A progressão Pokémon é própria do BigMon e fica separada do poder clássico e da curva do mcMMO.

## Experiência do jogador

Abra **/skills → Pokémon**. Clique em uma skill para ver as regras, o próximo nível, a última ação, cotas e recargas. Os livros são o diário. As setas percorrem o histórico de sete registros por página. Há atalhos para as ações da equipe. Use também `/skills pokemon <id> diario [página]` e `/skills pokemon <id> caderno [página]`.

| Skill | Crédito sem bônus | Recurso e comandos após `/skills pokemon` |
|---|---|---|
| Caçador Pokémon | 12, 12, 12, 6, 6 por espécie ao dia | `hunter pulso` no nível 10. Duas tentativas, três a partir do 30. Recarga de oito minutos. |
| Pesquisador | 18 pela primeira ficha, 8 por habitat adicional até quatro no total, 6 por revisita semanal elegível até dez ao dia | `researcher rota cobblemon:magikarp` depois da primeira ficha. Duas pistas no 5, horário no 10, biomas inéditos por espécie no 15, expedição no 30. `researcher fixar <id>` no 50 alterna uma das seis espécies da lista. |
| Treinador | 10 por vitória individual com golpe e nocaute. Até três por espécie a cada 30 minutos. Alvo de nível ≥ 60% do participante próprio mais forte | `trainer acampar <1-6>` em até 60 segundos. Descanse 15 segundos. Apenas participantes vivos e feridos. Recarga de 15 minutos. O caderno compara sua equipe com o último alvo escaneado na sessão a partir do 15. |
| Criador | 10 por eclosão comprovada, até três por espécie ao dia | `breeder comparar 1 2`. No 5 destaca diferenças, no 15 aceita um terceiro argumento de 1 a 6 para HP, ataque, defesa, ataque especial, defesa especial ou velocidade. Recordes no 30. No 50 use `breeder referencia 1` e `breeder conferir 2`. |
| Evolucionista | 24 por evolução, mais 12 na primeira descoberta de cada caminho. Até três por caminho ao dia | `evolutionist guia <1-6>` no nível 5. Pendências no 15, ramificações no 30 e famílias completas no caderno no 50. Condições opacas continuam indicadas como desconhecidas. |
| Pescador Pokémon | 10, 10, 10, 5, 5 por espécie ao dia | A Poké Rod precisa gerar um Pokémon. O diário mostra iscas no 5. O caderno compara biomas no 15, sugere pescaria no 30 e agrupa por ambiente no 50. A pesca clássica segue independente. |
| Companheirismo | 18 pelo maior marco conquistado no tick, aos 25%, 50%, 75% e 100% do máximo configurado | `bond dupla <1-6>` escolhe um parceiro para a sessão. Duas vitórias premiadas contra espécies diferentes com ele dão 30 XP por dia. Até três duplas. A escolha deve preceder a batalha. O histórico de vitórias persiste após reconectar. |

Consulte `/mctop evolutionist`, `/skills top evolutionist 1` ou `/skills rank evolutionist` e substitua o ID pela skill desejada. O chat usa as mesmas exclusões da classificação visual.

Cada skill permite dois ganhos em 60 segundos, até 720 XP ao dia, no horário de São Paulo. A semana começa na segunda. O teto é o nível 50, com 6.174 XP. Formas e shiny aparecem no histórico e compartilham a cota da espécie. Um salto de amizade consome os marcos menores. Recuperar amizade já premiada, receber o parceiro de outro jogador ou recarregar o jogo não reinicia os marcos.

O catálogo usa a identidade registrada em execução. Um ID registrado pode não ter encontro nesta montagem. O Pulso mantém a lista histórica de 14 espécies, forma padrão e bola básica. Essa lista só regula o modificador de captura. A rota verifica regras de habitat e não garante presença. Nenhuma recarga é reservada se não houver pista. Paleontologia concede um selo por espécie entregue. As jornadas do diário e os selos não repetem XP, missões ou itens.

## Instalação e reversão

1. Registre as versões, os pacotes de dados e os provedores ativos. Guarde cópias consistentes do JAR, da configuração, dos dados do Cobblemon e de `bigbangskills-pokemon.sqlite` junto ao mundo com o servidor parado.
2. Compile o candidato com Java 21. Use os caminhos locais dos dois JARs de compilação nas variáveis abaixo. O JAR de testes de campo com sufixo `field-lab` é exclusivo do laboratório.

   ```bash
   /home/pedro/.local/bin/codex-minecraft --leve -- ./gradlew --no-daemon --max-workers=3 \
     -PcobblemonJar="$COBBLEMON_JAR" -PcobblemonKotlinJar="$KOTLIN_JAR" \
     -Pfabric_loader_version=0.20.1 -Pfabric_api_version=0.116.19+1.21.1 \
     -Pmod_version=0.1.0-hml.26-retro.pokemon.4 -PpublicTestBuild=true :fabric:test :fabric:remapJar
   ```
3. Mescle o [exemplo de homologação](pokemon.properties) em `config/bigbangskills/pokemon.properties`. Preserve a política de chaves da instalação. Não copie a amostra indiscriminadamente. Sem configuração o módulo fica desligado. As três novas skills começam em `observe` quando omitidas. Em observação não concedem XP nem entram no ranking. Para testar cada uma isoladamente, altere somente seu ID para `active`. As opções booleanas aceitam `true` e `false`.
4. Em uma réplica isolada, reinicie e confira `adapter=1.8.4 activeContext=true` e `/skillsadmin pokemon contexto <jogador>`. Confira o estado individual da skill, sinais recebidos, proteções, espera da fila e entregas pendentes. Em build público, `bigmon-field=true` exige os provedores de [ResearchCoverage](../../common/src/main/java/com/bigbangcraft/bigbangskills/common/config/ResearchCoverage.java) inicializados e BigBangEventos e Battle Tower presentes. O build 1566 do Essentials não expôs a classe de regiões. No ensaio com o 1641 foi preciso ter uma seleção de equipe `spawn` e chunks registrados no FTB. O diagnóstico por jogador deve indicar bloqueio no spawn e campo disponível fora das áreas e atividades protegidas. Com o índice de regiões vazio, o campo permanece bloqueado mesmo que o adaptador tenha iniciado. Se faltar cobertura, corrija o provedor. Não desative proteções para liberar XP.
5. Confira o diário e o ranking individual após cada cenário. Novas skills não recebem Coroa, chapéu nem marcas. Nas quatro anteriores, mantêm-se as regras originais. Somente pesquisa e vitória podem emitir marcas no perfil de teste autorizado.
6. Para reverter um recurso, desligue sua opção e reinicie. Para interromper toda a concessão, use `mode=observe`. Para remover a integração, `mode=off`. O esquema é aditivo e preserva os recibos anteriores. O JAR anterior pode ocultar skills novas. Teste a leitura de uma cópia antes de retornar. Não substitua o banco em uso por uma cópia antiga sem conciliar as ações posteriores.

## Fronteiras operacionais

- O BigBangCobbleEvents 0.1.0 tem um diário próprio. Uma ocorrência ativa bloqueia inscritos e todos os pontos do perfil, incluindo os de migração. Uma entidade marcada pelo evento permanece inelegível. A consulta é somente de leitura e específica dessa versão. Se o diário estiver inacessível, com falha ou em versão incompatível, o campo é bloqueado. Confira a linha `bigbangcobbleevents` no diagnóstico antes de trocar a versão do provedor.

- A captura exige prova do encontro, do impacto e do armazenamento do mesmo indivíduo. A entrega observada fica pendente até a transação de XP terminar. O registro não comprova o salvamento durável do Cobblemon. Uma interrupção anterior à gravação da observação pode deixar a ação sem registro. Não há crédito automático por histórico da Pokédex, logs, transferência ou soltura. A captura permanece experimental.
- `battle-capture` cruza os eventos da mesma batalha. Uma captura não vale vitória. `fishing-encounters` habilita o uso do encontro de pesca nas outras skills. `snack-encounters` e `restore-wild` são independentes. A restauração exige a marca na entidade e a correspondência no banco. O índice de origens expira após 30 dias. Ao recarregar o chunk, o servidor confere também se o tipo de encontro continua habilitado. As marcas antigas sem tipo só voltam quando a pesca está permitida, pois o formato anterior não distinguia a pesca dos encontros naturais.
- O Cobbreeding 2.4.1 não fornece serial estável por ovo. Pilha ambígua ou entrega não comprovada fica sem crédito. Conteúdo idêntico de ovos distintos pode compartilhar o recibo. Consulte o [contrato do produtor](../COBBLEMON-BREEDING-CONTRACT.md). Incubação acelerada, reembolso e bônus de XP nativo continuam desativados.
- `python3 tools/pokemon-pace.py` reproduz cenários sintéticos de uma hora por dia. A simulação varia um limite de criação por vez. Não estima a frequência real de encontros. Os valores implementados continuam os da tabela.

Veja a [homologação no BigMon](HOMOLOGACAO-BIGMON.md) e as [validações anteriores](VALIDACAO.md).
