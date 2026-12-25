# Contrato de integração para Cobbreeding 2.4.1

O BigBangSkills depende de uma mudança no produtor para conceder XP de eclosão ou reduzir o tempo de incubação. A interface a seguir é uma proposta para uma alteração separada no Cobbreeding, a validar com os mantenedores. O JAR HML10 não registra um componente de ovo nem intercepta a eclosão.

## Pontos auditados

| Ponto no artefato 2.4.1 | Estado atual | Mudança necessária no produtor |
| --- | --- | --- |
| `PokemonPastureBlockEntityMixin.cobbreeding$addEgg` → `cobbreeding$set` | A origem de criação é identificável internamente. | Quando a produção realmente reserva uma vaga, persistir um serial aleatório e associar o ItemStack à operação que o emitiu. Produção sem vaga não gera recibo. |
| `PokemonEgg` e inventário do pasto | Componentes de propriedades, informação, tempo e versão chegam ao inventário. | Persistir serial em componente próprio. Vincular o primeiro responsável na retirada autorizada, incluindo o caminho de automação se este for suportado. Coleção sem ator verificável permanece inelegível. |
| `PokemonEgg.inventoryTick` (`method_7888`) | Chama `hatchEgg` e depois reduz a pilha. | Incorporar a reserva do serial, a verificação de pilha e a confirmação na operação de eclosão. O componente é uma referência ao registro, cujo estado é decidido no servidor. |
| `PokemonEgg.hatchEgg` → `HATCH_EGG_POST` | O evento precede a baixa do ovo, o resultado booleano de `PartyStore.add` não confirma a entrega para o consumidor do evento. | Publicar um evento de domínio após transferência confirmada e consumo recuperável. Reportar o UUID fixado do Pokémon e serial do ovo. |

A equipe, PC, inventário e journal não compartilham transação. Um evento posterior sozinho também não garante integridade após queda. O produtor precisa recuperar intenções pendentes e só publicar o recibo quando entrega e baixa tiverem sido conciliadas no mesmo salvamento.

## Operações para a alteração no produtor

1. **Emitir.** Atribuir `serial` no servidor somente à criação natural. Gravar `ISSUED(serial, pastureId, producedAt, timerInitial)` antes de disponibilizar o ovo. Propriedades/espécie e pasto são metadados de auditoria. Um ovo legado, originado de comando ou transferido fora da política continua no fluxo do mod, sem benefício das skills.
2. **Vincular.** Primeira retirada manual válida grava `holderUuid` uma vez. O piloto só reconhece o mesmo responsável no uso e na eclosão. Movimentações entre slots e reconexões preservam serial e vínculo. Transferência, cópia e outros caminhos continuam sujeitos ao fluxo normal do produtor, com o serial inelegível sempre que não houver procedência confirmada.
3. **Incubar.** Expor operação server-side no tick do inventário para o ovo autêntico do responsável, com duração restante em ticks e saldo de redução cumulativo na autoridade do produtor. Uma solicitação idempotente por serial que respeita a redução máxima e um piso aprovado. Confrontar slot e componente no momento da aplicação. Qualquer falha em comprovar identidade, contexto permitido ou consumo anterior recusa a redução. O lado do BigBangSkills não escreve o componente de timer diretamente.
4. **Eclodir.** A mesma autoridade muda `ISSUED → PENDING` uma única vez por serial e fixa o UUID da entrega. A pilha exata precisa conter aquele serial, ter quantidade um e corresponder ao registro. A entrega do Pokémon deve ser verificável e o ovo deve ter baixa definitiva. Um segundo item com o mesmo serial não pode realizar outra entrega premiável e nunca ganha outro serial.
5. **Reconciliar.** Com entrega já gravada, concluir a baixa, verificar a dupla e publicar `COMMITTED`. Com a pilha intacta e ausência verificável do Pokémon, retomar a mesma intenção usando o mesmo UUID. Dúvida sobre posse, entrega ou snapshot mantém `PENDING` retido para reconciliação. As duas confirmações precisam considerar rollback de mundo e não se apoiar só em inventários já carregados.
6. **Consumir o recibo.** Publicar `EggHatchedCommitted(serial, holderUuid, offspringUuid, completedAt, origin)` em uma fila recuperável do produtor. No BigBangSkills, usar o serial como raiz única, inserir recibo e creditar XP na mesma transação SQLite. Redelivery só confirma o mesmo resultado. Outro ator/filho para um serial já conhecido gera conflito, sem crédito.

## Critérios do primeiro E2E

- Dois Pokémon compatíveis no pasto, aguardar produção real, retirar o ovo e reabrir o mundo no meio da incubação. O serial e o responsável observados antes e depois têm de ser iguais.
- Comparar timer legítimo com piloto desligado e ligado, com retorno síncrono da redução efetiva e um teto claro. Observar o item baixar, a entrega do Pokémon e exatamente um recibo.
- Repetir pedido de redução, tentar reutilizar uma cópia do ItemStack no mesmo inventário e em outro jogador e tentar eclodir com equipe cheia. Verificar que há no máximo uma entrega premiável e uma reserva por serial. Simular interrupções antes/depois de cada persistência e replay do recibo.
- Exercitar ovos legados, comandos, automação e transferência, além dos contextos protegidos. O resultado do mod em cada cenário precisa ser conferido separadamente do crédito e da redução.

O piloto precisa de acordo sobre a política de transferências e automação antes da implementação. Não houve patch aplicado ao produtor, serial emitido ou eclosão certificada na HML10.
