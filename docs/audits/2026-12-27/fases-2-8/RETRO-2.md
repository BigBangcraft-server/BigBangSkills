# BigBangSkills · revisão do candidato Retro 2

27/12/2026 · [Plano aprovado](https://chatgpt.com/space/page_2485a7b7e2c88191803dd6317f103944) · [Fase 1](../fase-1/README.md) · [Primeira rodada, medições e retorno](README.md)

**8C · manter em homologação.** O candidato `0.1.0-hml.26-retro.2` incorpora a segunda rodada de correções. Nenhum servidor de produção recebeu esta versão. Faltam tentativas de iniciantes no pacote para decidir o fator PvE. Até lá, a meta de 30 a 60 minutos para a primeira ativa de Espadas está em aberto.

## Escopo e desempenho

As entregas 1A a 4C e 7B conservam os controles e as ressalvas da [primeira rodada](README.md). Retro começa em 0. O nível 50 exige 75.500 XP. O nível 1.000 é referência para os efeitos e a progressão continua depois dele. A troca de escala mantém o XP, recalcula poder e nível, e pode exigir que o jogador recupere habilidades. A geração de um saldo novo por comando nos testes serve para montar o cenário.

| Candidato de laboratório | SHA-256 |
|---|---|
| Fabric para HML26 | `a1fd1a0e7c32e8519872b7468b1d12a6460a85fcf29918bee5d0f0431e865742` |
| NeoForge clássico | `839437c5c0b4522118f282c8b075ad30e3144f5e599a832bafe85cbdb61cd129` |

A mesma receita de compilação da seção 8B anterior, com a versão interna atualizada, passou em cópia isolada com MySQL. Foram 332 testes no build e mais quatro casos exclusivos no núcleo na rodada seguinte. O relatório `candidato/junit.csv` reúne os 336 resultados mais recentes por módulo, sem falhas ou testes ignorados. São 1 da API, 220 de common, 80 de persistence-sql e 35 do Fabric. A validação inclui 70 verificações de estrutura, 15 contratos dos JARs reais, seis testes do analisador de ritmo e as 19 clássicas com restrições no perfil de laboratório.

[GameTests por cenário e loader](gametests-retro2.csv) · [Pilhas e desgaste](pilhas-retro2.csv) · [Matriz das 81 habilidades](habilidades-retro.csv)

O conjunto final tem 29 cenários. Foram 282 execuções aprovadas. As oito séries de 28 casos cobrem Fabric (`f`) e NeoForge (`n`) com os sufixos `measure` (1×), `three` (3×), `ten` (10×) e `limits` (1× com regras de drops alteradas). Duas séries finais de 29 casos (`proof`, em 1×) acrescentam a falha de Fundição. Os 130 registros de pilhas vêm de 13 quebras instrumentadas por série.

Para reproduzir, use `tools/gametest.sh --offline` e `tools/gametest.sh neoforge --offline`. Para os demais perfis, insira uma opção antes de `--offline` por vez, entre `--measure`, `--pve3`, `--pve10` e `--limits`. O script exige o relatório completo e ativa o lançador local antes do Gradle.

Em 2A e 8B, as séries de medição voltaram a executar 120 ticks por combinação em cada servidor dedicado. Com 100 novas marcas por tick, p50/p95/p99 em milissegundos foram 0,1801/0,2406/0,2868 no Fabric e 0,1993/0,3046/0,3522 no NeoForge. Entre as cargas de 0, 1 e 100 marcas, nenhum dos 720 ticks passou de 50 ms. Esse controle é distinto da inicialização do pacote com clientes.

## 5A e 5B · a economia continua em 1×

A prova com zumbi e os fatores 1×, 3× e 10× permanece separada da rota natural. No teste de recibos, 20 de vida a 3× dão 120 antes dos demais fatores. Com o bônus, o fator individual, o truncamento e o retorno decrescente do ensaio, três créditos somaram 374,4 XP (192 + 172,8 + 9,6) em três revisões. O controle inclui origens sem prêmio, alvos de chefes e animal de criação. Um aumento indiscriminado também favoreceria as rotas fáceis com alvos que pagam.

A montagem de referência inicia em Pacífico e o filtro de criaturas inclui os zumbis de controle. No laboratório, o modo Normal só foi usado para medir um Larápio invocado e voltou a Pacífico. Uma invocação isolada não dá uma taxa de encontros. Não há participantes reais registrados no [modelo anônimo](tentativas.csv).

- Usar uma linha por tentativa a partir de 0, com procura incluída. Manter as desistências, tentativas sem encontro e janelas completas sem alcançar o marco. Usar os campos de perfil, origem, alvo e força para estratificar.
- Executar `python3 tools/ritmo-espadas.py tentativas.csv` e repetir com `--por-perfil`. Os quartis de XP/h são por posto mais próximo entre todas as tentativas. O tempo mediano até o marco inclui somente quem o atingiu. Cada tentativa tem o mesmo peso na proporção de conclusão até 60 min e entre 30 e 60 min.
- Se menos da metade chegar em uma hora, a meta falhou na amostra. Verificar também chegadas antes dos 30 minutos e a distribuição por perfil. Projetar um fator com base na mediana a 1× e repetir a coleta, inclusive com as outras armas. A projeção não autoriza mudar a configuração. Se necessário, voltar a 1× para ações futuras sem reescrever créditos antigos.

## 6A a 6F · mecânicas e correções

| Entrega | Evidência e decisão |
|---|---|
| 6A | `mixedAxe` e `sessionBoundary` ampliam o preparo. A troca de sessão e a morte limpam a intenção sem gerar recarga. Na HML26 o comando de Espadas expirou sem golpe, o clique seguinte preparou a ativa e o golpe contra outro cliente iniciou a recarga. |
| 6B | `miningSpeed` e `fortune` medem o incremento de quebra no servidor, o desgaste e a retirada do modificador. Na HML26 a primeira terra da Broca Giga rendeu 120 XP básicos. A avaliação de tempo com o cliente está abaixo. |
| 6C | No Fabric o bônus agora copia a lista do próprio sorteio do bloco. A captura exige mesmo jogador, mundo, posição e estado, com consumo único e descarte ao concluir a quebra. NeoForge usa o evento de itens. Os testes comparam quantidades em cada pilha, inclusive com Fortuna. |
| 6D | `arrowFlight` usa disparos de Besta com Tiro Múltiplo e Perfuração, mudança de posição e arma, além da origem vetada, expirada ou de outra dimensão. Os impactos a 25 blocos e o ricochete são controlados. A prova da atribuição não percorre todas as colisões físicas de projéteis de mods. |
| 6E | `fallRoute` mede posição repetida, quatro posições de percurso, botas e agachamento. No ensaio de queda de 13 blocos, o rolamento simples deixou 17 de vida. O rolamento agachado evitou o dano subsequente. Vetar apenas o novo XP preservou a defesa. Manter a observação até avaliar falsos positivos em percursos naturais. |
| 6F | A [matriz](habilidades-retro.csv) relaciona cada efeito ao teste executado e ao cenário direto quando disponível. São 16 efeitos com cenário direto nos dois loaders, 62 com prova de regra no núcleo e três bloqueados por segurança de cadeia. A lança de teste usa graveto mapeado. O pacote não contém uma lança real confirmada. Não classificar a fruta de Cobblemon como arma. |

O teste de replantio revelou uma planta nova sem débito no NeoForge. O teste de invocação criou dois lobos com os 30 ossos originais. O teste de queda também falhou inicialmente porque o boneco tinha a tecla pressionada sem assumir a postura agachada. A correção nesse último caso foi na preparação do teste.

- `HerbalismActions` concentra a maturidade, o replantio e a conversão. A colheita madura pagou 50 XP e o crescimento seguinte permitiu mais 50. O replantio consumiu uma semente da mão secundária. Na configuração de controle, a transformação com cogumelos consumiu um de cada tipo. Conferir receitas de mods separadamente.
- No NeoForge a invocação passou a consumir a pilha em uso após o mundo aceitar a entidade. `pets` confirmou zero custo abaixo do nível exigido, dois lobos do dono correto, dez ossos restantes e limite de invocações.
- `terrain` e `seeds` exercitam mudanças de bloco. Rachaduras, conversões e pesca no gelo respeitam o acesso de construção. O veto na montagem foi testado diretamente para a picareta, o tijolo e a semente. A pesca no gelo tem prova nos servidores clássicos.

### Velocidade e itens

Em cada série, 12 quebras usaram Fortuna III e uma usou Toque Suave. Com Eficiência II e Pressa I, o incremento de referência passou de 0,021333335 para 0,064 no bloco do teste. A regra padrão produziu três pilhas iguais. Com `--limits`, que desliga o triplo, Veio Principal e o benefício para Toque Suave, Fortuna produziu duas pilhas iguais e Toque Suave ficou em uma. O desgaste ativo foi de dois pontos por quebra. A prova cobre a combinação do teste e não garante integração com outros geradores de itens.

Na primeira passagem com dois clientes, a picareta de diamante com Fortuna III, Eficiência II e Pressa I quebrou quatro minérios. A medida do clique até a primeira leitura do bloco como ar foi de 0,3037 s sem a ativa e de 0,4041, 0,4043 e 0,3536 s com a ativa. O desgaste acumulado foi 1, 3, 5 e 7. Os 9.600 XP, os 18 diamantes no inventário e no chão e a recarga confirmaram o efeito. Os tempos curtos, sozinhos, não mostraram aceleração.

Repetimos com um cliente, o mesmo modelo de ferramenta, os mesmos encantamentos e Pressa I. O coordenador consultou bloco e atributo a cada 50 ms enquanto mantinha o botão pressionado. Atributo de quebra 1 em repouso e 3 durante as cinco quebras ativas. A primeira obsidiana já foi acelerada. Na série com a ativa, o desgaste cresceu dois por bloco. Depois da expiração, os dois blocos de controle voltaram ao atributo 1 e custaram um ponto cada. O desgaste acumulado foi de 17. Os encantamentos permaneceram na ferramenta.

| Série | Obsidiana (s) | Minério de diamante (s) | XP total da série | Diamantes novos |
|---|---|---|---:|---:|
| Antes | 4,7923 e 5,1013 | 0,6063 / 0,6064 / 0,6063 | 7.500 | 10 |
| Durante | 1,9211 e 1,9201 | 0,4043 / 0,4046 / 0,4049 | 7.500 | 21 |
| Após expirar | 5,1606 | 0,5565 | 2.550 | 2 |

Nas duas séries de cinco blocos, a soma dos intervalos de clique foi 11,7126 e 5,0550 s. Projetando somente esses intervalos em um minuto, o resultado seria 38.420 e 89.021 XP/min, com 51 e 249 diamantes/min. A projeção exclui deslocamento, preparação, reposição, recarga e o intervalo entre cliques. Fortuna variou em cada quebra. A amostra mede o efeito local e não sustenta uma estimativa de rendimento econômico por hora. Preservamos as séries em `hml26/controle.csv` e `hml26/medicao/controle.csv`. A contagem soma o inventário e as entidades próximas. Na segunda passagem o perfil começou com oito diamantes, descontados do primeiro resultado.

## 7A a 7C · persistência

**7A · desconexão e repetição.** Além dos [ensaios de recuperação SQLite e MySQL](README.md#7a-a-7c--dados), `splitRecovery` testa a retirada de um lingote do forno e o desligamento da sessão nos dois loaders. Um gatilho no SQLite descartável interrompe somente o recibo de Reparo daquele perfil. A primeira leitura exige 12,5 XP em Mineração. A segunda exige 12,5 em cada origem, revisão 1, o mesmo identificador do primeiro evento e dois recibos ao todo. A reconexão lê os dois saldos e zero XP próprio de Fundição.

A primeira tentativa de teste esgotou 600 ticks antes de decorrer o segundo real de espera do serviço. O GameTestServer executa ticks sem manter 20 por segundo. Aumentamos apenas o prazo do teste. O teste exige que a fila esvazie e o banco volte ao estado saudável antes da reconexão. Os XMLs registraram 1,054 s no Fabric e 1,049 s no NeoForge. A falha SQL deliberada aparece no log. A injeção depende do marcador de banco descartável do script e fica fora dos JARs de distribuição.

**7C · custo inicial medido.** O [ensaio de abertura](abertura-pokemon.csv) usa 20 amostras por combinação com 1 ou 101 proprietários. `LedgerProbe --migration` prepara histórico com e sem XP, recria o índice, repete a operação idempotente e confere os totais, as ações zeradas e o `quick_check`. O tempo medido exclui abrir a conexão. A cópia do destino e a concorrência real ainda podem mudar o custo.

| Ações | Proprietários | Criação p50 (ms) | Criação p95 (ms) |
|---:|---:|---:|---:|
| 1.000 | 1 | 3,008 | 3,539 |
| 1.000 | 101 | 2,960 | 3,480 |
| 50.000 | 1 | 11,998 | 13,635 |
| 50.000 | 101 | 11,4365 | 14,528 |

## 8A a 8C · montagem Fabric e retorno

**8A.** `closeRanking` confere atalhos, arraste, item na mão, cursor, fechamento durante a consulta e o saldo após a resposta. No pacote, a grade, a ficha, o nível zero, o preparo, o ranking e as trilhas foram inspecionados com perfis sintéticos. Os clientes usaram as escalas 2 e 1. O texto do chat aberto pode sobrepor temporariamente a barra de ação na resolução de 960 × 640. No segundo ensaio as dicas capturadas foram Maças e Espadas. Revalidar as fichas de Adestramento e Corte de Madeira, outras resoluções e avisos simultâneos. Em Mineração, a preparação de quatro segundos é da Super Quebra. A Mineração Explosiva conserva a ativação própria com TNT.

**8B.** O laboratório Fabric conferiu os 105 JARs de servidor e 92 do cliente, com apenas um Skills no servidor e nenhum no cliente. A lista carregada incluiu dependências internas, totalizando 241 componentes no servidor e 215 no cliente. A extensão do Cobblemon 1.8.4 ficou ativa. O manifesto tem Gyms 0.5.6, o Porto da versão 0.8.22+porto.galeria.votes.5 e a mesma combinação de provedores da primeira rodada. Os dois ensaios seguintes usaram os mesmos hashes.

1. **Duas conexões e retorno.** O comando de preparo não gastou recarga ao expirar. O ataque real contra o segundo perfil gerou 120 XP além dos 75.500 iniciais em Espadas. O ranking mostrou 75.620 e o relógio de Espadas sobreviveu à reconexão. O contexto de Safari foi vetado. Antes da licença, a pedra permaneceu intacta, a picareta ficou sem desgaste e a Super Quebra continuou pronta. O pedregulho e os tijolos ficaram inalterados. A licença sintética foi inserida com o perfil desconectado. A conversão autorizada deixou três das quatro sementes e o tijolo rachou. O Larápio perdeu seis de vida e a última consulta mostrou 75.626 XP.
2. **Leitura com a versão anterior.** Na exportação de BBC2 para BBC1, os vencimentos de Espadas, Escavação e Mineração permaneceram idênticos até os nanossegundos. O leitor `porto-menu.3` voltou com a extensão ativa e confirmou 75.626 XP no ranking. O coordenador recebeu sinal 143 após o salvamento do servidor. A verificação independente em modo somente leitura confirmou integridade, cinco saldos, revisões, soma por habilidade e 14 recibos distintos. Os IDs da primeira leitura estavam apenas na memória do processo interrompido.
3. **Nova passagem sobre a mesma base de teste.** O servidor foi reaberto com a mesma cópia do SQLite e o perfil sintético licenciado. Os 14 eventos existentes foram relidos. Para medir a velocidade, o comando de teste voltou a fixar Mineração em 1.000, levando o saldo de 11.019.600 para 11.010.000. As 12 quebras seguintes somaram 17.550 XP, chegando a 11.027.550 na revisão 19. O teste confirmou que os 14 eventos anteriores permaneciam no extrato de 27 eventos. A recarga ativa de Super Quebra conservou o vencimento na exportação. O retorno completo ao leitor anterior conferiu integridade do SQLite, os cinco saldos, escopos, revisões e os 27 recibos, inclusive identificadores de evento, habilidades e valores. Nenhuma divergência. O ranking de Espadas permaneceu em 75.626 XP. O processo anterior levou cerca de meio minuto para sair após salvar os mundos. Uma amostra mostrou uma thread de pool em espera temporizada com o banco do Skills já encerrado, sem evidência suficiente para atribuir a causa.

| Habilidade | Primeiro retorno, XP | Revisão |
|---|---:|---:|
| Escavação | 75.620 | 2 |
| Herbalismo | 11.010.000 | 1 |
| Mineração | 11.019.600 | 6 |
| Espadas | 75.626 | 4 |
| Desarmado | 1.020 | 1 |

**8C.** Repetir a verificação se a montagem mudar. A licença natural da Jornada, o desempenho da entrada em mundo real, os itens e interações de mods indicados na matriz e o ritmo de iniciantes continuam pendentes. O [procedimento de retorno](README.md#retorno-em-futura-janela-autorizada) mantém os registros recentes e exporta as recargas antes de trocar o leitor. O pacote de evidências contém somente recortes técnicos do laboratório, inclusive as interrupções. A publicação e as mudanças em produção continuam fora desta entrega.
