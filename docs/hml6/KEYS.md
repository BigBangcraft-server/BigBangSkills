# Chaves físicas V3 no laboratório

## Decisão de compatibilidade

O candidato inclui classes Java de teste de integração server-side em `persistence-sql`, sem dependência obrigatória de Essentials. Nenhum listener chama o emissor no Fabric, nenhum item é criado no jogo, o modo padrão é OFF e as caixas existentes permanecem intactas. Alterar um arquivo isoladamente não instala a integração.

A leitura do BigBangEssentials em [0e9a8023](https://github.com/BigBangcraft-server/BigBangEssentials/tree/0e9a8023dafa821861ea7eea986654b5f5c98339) encontrou os seguintes pontos em `common/.../crates/service`:

- `CrateKeyService.givePhysicalKey(player, keyId, 1, source, idempotencyKey)` copia o modelo e aplica a marca oficial. A API exige jogador online. A assinatura observada identifica o tipo de chave, sem atestar por si só o proprietário e a origem individual. Nunca fabricar NBT ou assinatura pelo Skills. O coordenador deve conferir definição física, modelo, autorização e vínculo antes da entrega.
- `CratePendingDeliveryService.deliverOrStore` pode derrubar a sobra quando a caixa postal falha. O retorno de sucesso de `givePhysicalKey` não prova inserção durável de uma unidade com serial. O adaptador exige uma resposta inequívoca. Não usar comando ou API que selecione automaticamente saldo virtual.
- `CrateOpeningService` linhas 117–125 registra a chave esperada como VIRTUAL/PHYSICAL. Linhas 195–198 compensam o primeiro ID aceito por `giveVirtualKey`. A rotina de repetição também usa crédito virtual. Se A e B são aceitas e B saiu da mão, trocar B por saldo A perde a identidade original. O contrato testado requer o recibo efetivo de consumo. Essa correção ainda precisa existir no provedor oficial antes da ativação.
- Os pares propostos no plano V3 são `crate_cobre` / `crate_cobre_key` e `crate_ferro` / `crate_ferro_key`. A presença dessas definições em produção não foi comprovada. Falta de registro, tipo virtual, chave de outra caixa, modelo ausente ou origem desconhecida devem interromper a emissão. Nenhuma intervenção em Sellall, gemas, VIP ou economia.

## Isolamento do diário de laboratório

Para conferir um delta, o coordenador fornece ao construtor de PhysicalKeyPilot o ProgressionScope e o serverId exatos do repositório autorizado. O construtor sem partição recusa ações dependentes de XP. A vitória de Dungeon continua dependendo do diário externo e de configuração explícita. A conferência de partição não substitui a prova de origem, nem conecta o piloto aos loaders. Mantenha OFF.

## Quem pode originar uma chave

O servidor deve manter um diário imutável por ação, com a raiz estável do fato, horário da ação, UUID do titular, acesso, equipamento e materiais rastreados, instância e ID do lançamento confirmado. O diário é a fronteira de confiança. Toda a cadeia precisa ser gratuita. Entrada de cliente, comando, log, nome do jogador, valor de XP e mensagens não constituem prova. Não excluir alguém por ser VIP. Recusar somente a origem paga, mista ou duvidosa, inclusive bônus de terceiro, reentrada e ticket de prêmio.

1. No teste Java, a fonte elegível inicial é um minério de ferro em mundo de laboratório gratuito, com geração e posição determinísticas e uma quebra aceita pelo motor. A prova é uma fixture de servidor. No mundo real, exigir geração única, mundo e dimensão, bloco natural, proteção de região, ator real, ferramenta livre, quebra individual confirmada, sem Silk Touch, explosão, cadeia, máquina ou colocação anterior. O minério preparado por comando no teste de rede valida XP e continua inelegível para chave.
2. O produtor grava a relação entre raiz e deltas e mantém uma fila durável até a confirmação. O consumidor `PhysicalKeyPilot.accept(root)` consulta `Journal.find` e exige em `xp_ledger` o jogador, fonte, skill, razão e delta positivo já visíveis em outra conexão. A falta do commit devolve WAIT_FOR_COMMIT. O jogador nunca escolhe os campos de `Action`. Os vários deltas de uma ação não constituem novas raízes. Smelting, Salvage, restauração, administração e pais derivados não estão na lista. Hoje o diário é injetado pelo teste. O `void addXp` e o UUID por delta da API existente não fornecem essa prova.
3. Ative pesca no laboratório somente para anzol vanilla com captura manual reconhecida e UUID do anzol, sem transferência de crédito de tesouro. A pesca AFK continua bloqueada. Dungeon só entra com vitória liquidada e identificador único da participação, sem exigir XP de Skills. Instância suspende coleta. Nenhum comando de admissão vale como vitória. Ambos começam desabilitados.
4. Um worker de I/O processa na ordem dos eventos por titular. O bloqueio SQL por conta serializa estado e cotas. Raiz e delta são únicos, reenvio idêntico retorna REPLAY, conflito é recusado. Um novo lançamento de XP para a mesma raiz não gera uma segunda chave. Não misturar modos na mesma conta e banco. Use schema descartável distinto em cada comparação. Ordenação tardia pode descartar uma marca. Não ativar sem uma fila ordenada, durável e observável.
5. O estado da conta e a decisão de chave são gravados juntos. FIXED pode gerar PENDING. SIMULATE só gera SIMULATED, sem entrega. A reserva SENDING é persistida antes de `PhysicalDelivery.Provider.giveOnce`. O provedor precisa agendar o inventário na thread do servidor, manter o mesmo ID de operação e provar o resultado. FULL e OFFLINE garantem zero inserções e preservam a pendência. Exceção deixa SENDING. UNKNOWN segue para REVIEW. Ambos exigem reconciliação antes de qualquer nova tentativa.
6. A abertura exige proprietário, serial, mão principal, chave compatível, base física registrada e autorização. O diário oficial de consumo deve confirmar o ID de abertura e a chave exata. Só NONE_PROVEN permite devolver o mesmo serial e tipo. O ID da abertura deduplica a compensação. DELIVERED encerra. UNKNOWN bloqueia estorno e repetição. Os testes usam um provedor substituto. Não há chamada ao inventário real nem compromisso distribuído entre SQL e Minecraft.

## Configuração e ritmo

[Arquivo comentado](keys.properties) para `KeyPolicy.loadOrCreate`. O coordenador de laboratório instancia o adaptador em schema próprio, inicializa as tabelas e fornece o diário. Não apontar para o banco público. O leitor exige todas as chaves, rejeita campos extras ou repetidos e restringe as probabilidades a 0–100, dia a 1–18 e semana a 1–126. Para testar o perfil recomendado altere apenas estas entradas no exemplo completo.

```properties
mode=FIXED
fixed.marks=7
fixed.ironEvery=4
mining.enabled=1
fishing.enabled=0
dungeon.enabled=0
```

Uma marca global por minuto alinhado ao relógio, independentemente de XP, Fortune ou volume. Dia e semana em America/Sao_Paulo, segunda-feira como início semanal. Limite verificado antes da tentativa. A coleta reinicia diariamente. A garantia da Dungeon atravessa a meia-noite. Na trilha fixa, cada quarta chave de coleta é Ferro. Uma eventual Dungeon fixa paga Cobre a cada duas vitórias.

Na comparação SIMULATE, cinco marcas dão 50% e a próxima tentativa após falha é garantida. Peso de Ferro 20%, ou 30% se todas as marcas do grupo vencedor vierem de níveis de gameplay confirmados ≥5. Cobre recebe o restante. O nível administrado não comprova especialização. A Dungeon usa garantia independente de 50% na primeira vitória e 100% na segunda após falha, com 25% de Ferro. Não há multiplicador pago, prêmio de acesso pago nem emissão aleatória ativa. Não configurar chances por delta ou uma cota nova a cada skill. Para testar outra origem, defina o critério de elegibilidade e o agrupamento por fonte **antes** do mesmo contador global.

[Simulação](keys-pace.csv) com semente 61721, 10 mil sessões por linha, 18 linhas. Frações de minutos elegíveis de 55%, 65% e 80%. Médias em 30 min / 60 min, começando sem marcas. A simulação de chaves é independente da de XP. Uma hora com 30 minérios não pode automaticamente gerar 33 minutos válidos.

| Hipótese | Iniciante | Intermediário | Veterano |
|---|---:|---:|---:|
| V3 fixa, 8 marcas | 1,65 / 3,69 | 2,00 / 4,43 | 2,60 / 5,56 |
| Teste fixo, 7 marcas | 1,93 / 4,29 | 2,35 / 5,15 | 2,98 / 6,43 |
| Variável apenas simulada | 1,82 / 4,02 | 2,22 / 4,81 | 2,84 / 6,02 |

Para uma economia de volume, testar primeiro sete marcas. Manter oito como controle. Se o ganho ficar abaixo da meta, conferir fontes recusadas e minutos válidos. Medir p50/p90 da primeira chave, chaves ganhas e abertas, concentração, estoques, recusas, pendências, tempo até o Porto e venda dos prêmios. Se o consumo de básicos cair mais de 15% em coortes comparáveis, reduzir valor antes da frequência. Travar novas emissões ao detectar duplicação, desvio virtual ou procedência inválida.

### Evolução de loot, skills e caixas

Exemplo conceitual para cadastro futuro no Essentials, sem importação automática. Uma unidade fixa por abertura, com prova de origem e prévia gratuita. Não reutilizar uma chave fixa numa tabela aleatória.

```json
[
  {"crate":"crate_cobre","physicalKey":"crate_cobre_key","loot":[{"item":"cobblemon:poke_ball","amount":1,"weight":100}]},
  {"crate":"crate_ferro","physicalKey":"crate_ferro_key","loot":[{"item":"cobblemon:great_ball","amount":1,"weight":100}]}
]
```

Confirme os IDs no registro do pacote e os formatos de dados do provedor. Para uma caixa nova cadastre primeiro uma base física própria e uma chave pessoal distinta, bloqueie virtual e troca por saldo, valide loot com pesos positivos normalizados e teste prévia, falha e devolução antes de ampliar a lista fechada no adaptador. Para uma skill nova especifique origem, prova e mínimo por janela, por exemplo 3 troncos, 12 escavações ou 6 colheitas maduras. O piloto ainda não aceita essas três fontes. Exigir versão da política, teste de repetição e exclusividade com Dungeon. Ouro, Diamante e Netherite ficam reservadas a marcos rastreáveis da V3, fora da emissão comum. Um benefício fixo separado, como cosmético determinado ou kit de suprimentos sem acesso a sorteio, pode ser avaliado sem alterar o VIP vigente.
