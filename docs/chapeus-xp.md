# Chapéus e experiência no servidor

O cálculo é opcional e vem desligado. Usar o provador v2 do Addons, com 23 modelos, e os recibos permanentes de 15 gemas do Essentials. A seleção é única por jogador. O cliente não informa valor, posse ou percentual. A vitrine é responsável pela paginação, preço e disponibilidade. Não alterar as verificações de integridade de VitrinePack nem ativar esta coleção na HML21.

## Regras atuais

- 17 clássicas e quatro Pokémon têm XP próprio. A consulta ao Essentials ocorre na thread do servidor, após a permissão de jogo. Uma resposta ausente ou inválida vale zero. O bônus só se aplica à habilidade do chapéu confirmado.
- Na integração com Buffs, preservar a base reduzida pelo anti-farm e somar o adicional uma vez. Um evento com 100 de base, 150 após modificadores e chapéu de 10% resulta em 160. Se o valor normal cair para 50, o total é 55. O adicional conta para retornos decrescentes. A confirmação e a recuperação usam o mesmo evento.
- O ledger Pokémon calcula o extra inteiro no recibo original, limitado pelo espaço diário e total. Repetição, conflito e teto não concedem XP adicional. Marcas de teste usam a base. Revisitando com base 6, o extra arredonda para zero, preservando a contagem de revisitas.
- Rodar HeadBonusTest, DiminishedReturnsTest, ChildSkillAndSalvageTest e PokemonLedgerTest antes de uma homologação conjunta com dois jogadores sintéticos. Comparar os totais após religar a base de teste, trocando os chapéus e repetindo um evento. Validar também o adaptador Cobblemon 1.8.4, os vetos de atividades e os novos hashes em ambiente descartável.

## Salvamento e Fundição · XP de prática local no Fabric

A XP clássica continua com a mesma semântica. Em `PlayerProgress.refreshDerived`, Salvamento e Fundição têm XP zero e nível médio dos pais. Salvamento deriva de Reparo e Pesca. Fundição deriva de Mineração e Reparo. O poder total ignora ambas. Não há novo nível, ranking, recompensa, moeda ou chave.

### Fluxo de crédito

1. **Fundição, Aro Cometa.** `FurnaceResultSlotMixin` exige retirada por jogador, contador positivo e forno em área válida. A ação mapeada em `FabricBootstrap.recordSmelting` recebe o valor da tabela de Fundição. O serviço original `processChildAward` distribui a base entre Mineração e Reparo e devolve o total aceito. Apenas na volta dessa chamada, após aceite com identificador e valor positivo, uma saída vanilla mapeada pode marcar prática. Barras de ferro, ouro e cobre, fragmentos de netherita, diamante, esmeralda, carvão, lápis-lazúli, redstone e quartzo são as saídas consideradas. Não há chamada adicional por pai, orbe, funil, segundo produto ou recuperação de SQL.
2. **Salvamento, Cartola Meia-noite.** A interação passa pelo veto de área, regra do item, perfil carregado, confirmação configurada, nível e resolução de rendimento. O jogo consome a ferramenta e entrega os materiais normalmente. O legado não chama o serviço de XP. A prática só conta após o consumo completo de uma unidade válida com pelo menos 10% de desgaste, ainda utilizável. Livros, quantidade de materiais e cliques de confirmação não multiplicam créditos.

### Saldos e limites

- `-Dbigbangskills.headPractice.enabled=true` habilita a prática no próximo boot de laboratório. Padrão desligado. A opção desligada preserva os leitores dos dados e não concede prática ou registra o comando. Em modo ativo, `/skills pratica` consulta os dois saldos do próprio jogador. A mensagem de ação separa valor base, adicional e acumulado.
- Escolha inicial para ensaio, 1 XP de prática por tipo de item elegível por dia, até 10 tipos por especialidade no fuso de São Paulo. Salvar em centésimos. Com o chapéu certo a 10%, a primeira ação rende 1,10. Trocar o chapéu, usar outra pilha, reparar, refazer o mesmo tipo ou repetir o evento não renova o crédito diário. Recuo de relógio não reabre dias. Ajustar esse balanço exige revisão antes da liberação.
- Para o extra, exigir também as opções de prévia e bônus do Essentials, o provador multiplayer e a seleção com recibo confirmado. `HeadSkillXp.practicePercent` é exclusivo das derivadas. `percent` segue retornando zero para ambas. Sem integração ou com consulta pendente, a prática habilitada só concede a base. Veto de atividade, perfil falso, espectador, criativo ou OP não geram prática.
- O Fabric guarda em cada jogador os anexos privados `bigbangskills:practice_salvage` e `bigbangskills:practice_smelting`. Cada anexo mantém total, dia e lista limitada de tipos juntos, com cópia na morte. O salvamento acompanha o arquivo do jogador, sem segundo recibo financeiro ou evento de progressão. A prática é local ao mundo, sem sincronização entre servidores. Uma queda antes da gravação pode perder o último incremento. A persistência não é uma transação distribuída com o banco clássico. Não usar para resgate ou prêmio.
- Sem mudança de versão ou hash da HML21. Antes da homologação conjunta, o responsável pela montagem deve validar as versões e os hashes dos novos binários e a política dos ambientes. A vitrine mantém a venda desligada. Não apresentar a prática como multiplicador dos níveis clássicos.

### Aceite em ambiente descartável

Rodar com duas contas sintéticas sem OP e inventários equivalentes. Com a opção desligada, conferir o rateio original e ausência de comando. Com ela ligada, comparar A com chapéu e B sem chapéu. Verificar 1,10 e 1,00 na primeira ação e zero em repetições do mesmo tipo. Conferir os mesmos deltas clássicos para A e B, sem alterar os materiais, as marcas ou a XP vanilla. Testar troca de peça, remoção do recibo, barreiras de área, automação, reinício, reconexão, respawn, mudança de dimensão e retorno à opção desligada. Conferir os dados antes e depois de reativar apenas no laboratório.
