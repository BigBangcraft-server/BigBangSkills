# HML9 · benefícios de campo do Cobblemon

Base `3dc8fc5984a995fc4e48d28b83cb5507ba6c2a76`. Fabric 1.21.1, Java 21, Cobblemon Fabric 1.8.4. As instruções de compilação da [HML8](COBBLEMON-HML8.md) continuam aplicáveis com a versão `0.1.0-hml.9`. A integração passa pelo mesmo adaptador opcional da HML8. Os três benefícios desta revisão começam desligados.

| Uso | Configuração adicional no modo ativo | Efeito e restrição |
|---|---|---|
| `/skills pokemon researcher rota cobblemon:bidoof` | `field-route=true` | Após a primeira ficha válida, consulta a tabela de spawn comum carregada no servidor. Retorna até um bioma no nível 1, dois no 5, faixa de horário explícita a partir do 10 e prioridade para biomas sem ficha a partir do 15. Recarga de `300−4(L−1)` segundos e até dez usos por hora móvel. |
| `/skills pokemon trainer acampar 1` | `acampamento=true` e `trainer-credit=true` | Em até 60 s de uma vitória registrada, escolhe por espaço um participante vivo, ferido, próprio e ainda na equipe. Quinze segundos de descanso, com posição, HP, titularidade e contexto conferidos. Cura até o menor valor entre HP faltante e `15+0,5(L−1)%` do máximo, arredondado para baixo. Recarga de 15 min, seis/dia e um único recibo por vitória. |
| `/skills pokemon hunter pulso` | `pulso=true` | Nível 10 do Caçador, janela de `90+3(L−1)` s, até duas bolas básicas ou três no nível 30, vinculadas ao primeiro alvo aceito. Recarga de oito minutos. A taxa intermediária sobe `min(taxa×(0,15+0,005(L−10)), 12)` unidades. |

A rota lê regras ativas de spawn terrestre da categoria comum para espécies da lista pública. Ela resolve biomas do registro, aplica condições e anticondições de bioma conhecidas, recusa formas explícitas e nunca consulta entidades, carrega chunks, monta coordenadas ou teleporta. A condição informada representa parte de uma regra habilitada. Clima, waypoint, Transecto e faixa de horário cuja regra é inconclusiva ficam fora desta revisão.

O Acampamento emite `PokemonHealedEvent` antes de ajustar o HP, respeita cancelamento e limita o coeficiente aceito. Movimento, dano, troca de Pokémon, desconexão, início de batalha ou entrada em outro contexto invalidam o descanso. A reserva é feita antes da aplicação. Queda, cancelamento tardio ou veto após reserva podem consumir o uso, sem cura retroativa. Essa escolha evita aplicar a mesma cura novamente na recuperação de uma gravação interrompida. PP, status, HP de Pokémon desmaiado e XP Pokémon permanecem intactos.

O Pulso atua no evento `POKEMON_CATCH_RATE` do calculador Cobblemon padrão. Exige bola básica física, impacto previamente aceito, mesmo jogador e criatura, origem natural, forma padrão, fora de batalha e taxa de entrada igual à do formulário nativo. A mesma bola só modifica a taxa uma vez. Os valores mostrados são unidades de taxa intermediária. O calculador continua aplicando HP, status, críticos e tentativas nativas.

## Provedores e limites

A lista de mods válida para os efeitos continua restrita à montagem mínima. Cobbreeding, RCT, Safári, Dungeon, Raid Dens e outras extensões desconhecidas vetam os efeitos mesmo quando suas flags estão habilitadas. Ainda falta um provedor opcional, com versão e contrato de contexto comprovados, para cada atividade protegida. O simples carregamento conjunto comprova o bloqueio, sem homologar perímetro, fila, espectador ou recuperação.

| Bloqueio | Prova necessária |
|---|---|
| Eclosão e incubação | Cobbreeding 2.4.1 publica o POST antes de decrementar o ovo e sem serial de produção. O ponto de emissão do serial é o produtor do pasto. Confirmar consumo e armazenamento do mesmo filhote. Provar unidade e atualização do timer sobre esse mesmo serial. Ver [HML8](COBBLEMON-HML8.md). |
| Bônus de XP Pokémon | Correlacionar batalha, ganho nativo e nível oficial do RCT. O evento PRE não transporta `battleId`. Falta um teste de margem real na ordem de aplicação do RCT. |
| Reembolso | Provar débito inicial da unidade e desfecho definitivo sem devolução/drop nativos. `POKE_BALL_CAPTURE_CALCULATED` só comunica resultado intermediário. A falha terminal passa por método privado. |
| Rota em atividades protegidas e novos efeitos ligados a comércio/chaves | Manter fora até provar contexto e autoria. Esta revisão não publica créditos externos. |

A configuração de exemplo é `mode=active`, acrescida somente das flags a testar. Para rollback do laboratório, desligar as flags ou voltar ao JAR HML8 mantendo o SQLite lateral. A tabela `pokemon_effect` é aditiva e conserva recargas e cotas após a reabertura.
