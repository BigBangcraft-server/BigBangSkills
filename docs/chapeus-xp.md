# Chapéus e experiência no servidor

O cálculo é opcional e vem desligado. Usar o provador v2 do Addons, com 23 modelos, e os recibos permanentes de 15 gemas do Essentials. A seleção é única por jogador. O cliente não informa valor, posse ou percentual. A vitrine é responsável pela paginação, preço e disponibilidade. Não alterar as verificações de integridade de VitrinePack nem ativar esta coleção na HML21.

## Regras atuais

- 17 clássicas e quatro Pokémon têm XP próprio. A consulta ao Essentials ocorre na thread do servidor, após a permissão de jogo. Uma resposta ausente ou inválida vale zero. O bônus só se aplica à habilidade do chapéu confirmado.
- Na integração com Buffs, preservar a base reduzida pelo anti-farm e somar o adicional uma vez. Um evento com 100 de base, 150 após modificadores e chapéu de 10% resulta em 160. Se o valor normal cair para 50, o total é 55. O adicional conta para retornos decrescentes. A confirmação e a recuperação usam o mesmo evento.
- O ledger Pokémon calcula o extra inteiro no recibo original, limitado pelo espaço diário e total. Repetição, conflito e teto não concedem XP adicional. Marcas de teste usam a base. Revisitando com base 6, o extra arredonda para zero, preservando a contagem de revisitas.
- Rodar HeadBonusTest, DiminishedReturnsTest, ChildSkillAndSalvageTest e PokemonLedgerTest antes de uma homologação conjunta com dois jogadores sintéticos. Comparar os totais após religar a base de teste, trocando os chapéus e repetindo um evento. Validar também o adaptador Cobblemon 1.8.4, os vetos de atividades e os novos hashes em ambiente descartável.

## Salvamento e Fundição · proposta para decisão

Em PlayerProgress.refreshDerived, as duas projeções recebem XP zero a cada atualização e nível médio dos pais. O método processChildAward divide a XP de Fundição entre Mineração e Reparo. Em Salvamento, o fluxo de sucesso consome o objeto e produz materiais, sem chamada de crédito. Multiplicar a entrada do rateio premiaria os pais. Gravar XP no objeto projetado perderia o valor ao recarregar.

Proposta de progresso de prática exclusivo para cada uma das duas especialidades, a aprovar antes da implementação. Armazenar o acumulado separado do nível derivado, com uma chave por jogador, habilidade e operação autenticada. O nível médio, o poder, os rankings, os materiais e a XP vanilla permanecem intactos. O extra de até 10% só se aplica à prática local. A interface precisa rotular essa métrica separadamente de XP normal.

1. **Fundição, Aro Cometa.** Usar uma única retirada manual autorizada do slot de saída, com removeCount positivo e receita conhecida. Aguardar o aceite da operação de Fundição em processChildAward. Usar o total efetivo aceito, antes de qualquer bônus de chapéu, como referência de prática. Associar a prática ao mesmo identificador persistido da retirada. Nunca reagir a cada pai, à segunda fundição ou aos orbes. Rejeitar coleta automática, reenvio, cancelamento e saída sem procedência.
2. **Salvamento, Cartola Meia-noite.** Confirmar a ação em FabricBootstrap.salvage após validar regra, nível, material, dano e consumo de uma unidade. Identificar a operação antes do consumo e confirmar o sucesso uma vez. Proposta de uma unidade de prática por ferramenta elegível, com frações fixas, limite diário e deduplicação de ciclo de recraft. Exigir procedência verificável e negar o crédito se a origem ou a confirmação for incerta. Não usar quantidade de materiais ou livros como multiplicador.

As duas peças continuam sem bônus e fora de venda. Aprovar primeiro a finalidade da prática e seu limite. Um teste de aceitação deverá demonstrar que equipar cada peça preserva exatamente a XP dos pais observada sem chapéu, inclusive após reconexão e reenvio.
