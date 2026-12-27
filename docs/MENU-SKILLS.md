# Painel de skills

![Grade direta e alternativa por categoria, com dados fictícios](menu-skills.png)

A grade direta evita uma etapa para consultar as 19 clássicas. O layout usa o baú de cinco linhas do cliente 1.21.1, com a mesma lógica de consulta do servidor para os dois loaders. A alternativa por categorias exigiria mais uma tela. O desenho compara slots e exemplos de texto, com abreviações no lugar dos itens. A interface real usa itens vanilla e a escala definida pelo cliente.

- Abra `/skills`. Passe o mouse sobre cada item. Só os botões com **» Clique** respondem ao clique esquerdo. A seta volta e a barreira fecha. A tela não ativa habilidades nem movimenta itens.
- O nível e os benefícios refletem o momento em que a ficha abriu. Reabra para atualizar. Chances base pressupõem ação elegível e força máxima. Área, alvo, equipamento, saques secundários e configuração podem mudar o resultado.
- Clique na estrela para abrir o poder geral ou no lingote de ouro da ficha para ver o top daquela habilidade. Use **Anterior**, **Próxima** e **Minha posição** para navegar. O painel e o chat compartilham a classificação.
- No Fabric, o olho abre as quatro trilhas do Cobblemon quando a extensão está disponível. Respeita as condições de consulta do jogador. O painel não emite XP ou chaves.
- `/skills texto` mantém o resumo. Continuam disponíveis `/skills mining`, `/skills top mining`, `/skills ability` com os argumentos e os comandos Pokémon. Administração permanece separada.

## Comandos de consulta

| Comando | Resultado |
|---|---|
| `/skills ajuda` | Lista de consultas com atalhos clicáveis. |
| `/skills top` ou `/mctop` | Poder geral, com dez jogadores por página. |
| `/skills top 2` | Segunda página do poder geral. |
| `/skills top espada` ou `/mctop swords` | Top de Espadas por XP acumulado. |
| `/bigbangskills top espadas 2` | Segunda página de Espadas. |
| `/status top mineração` | Classificação de Mineração. Também aceita `mineracao` e `mining`. |
| `/skills rank` ou `/mcrank` | Sua posição geral e nas habilidades com XP. Clique na posição para abrir a página correspondente. |
| `/skills rank espada` | Sua posição em Espadas. |
| `/skills status`, `/skills stats` ou `/mcstats` | Poder, XP acumulado e níveis das habilidades principais. Clique no nome para consultar a ficha. |
| `/skills espada` | Progresso, desbloqueios, recargas e regras de Espadas. |
| `/skills recargas` ou `/mccooldown` | Níveis exigidos, habilidades prontas, efeitos ativos e tempo restante. |

`/bigbangskills` e `/bbs` apontam para `/skills`. Os atalhos externos, inclusive `/status` e `/stats`, só são registrados se o nome estiver livre. O comando `/top` continua reservado ao teleporte do Essentials. O console pode consultar o top. A equipe com permissão de nível 2 também pode usar `/mcrank NomeOnline` para consultar outro jogador. Nomes de habilidades têm preferência sobre nomes de jogador. O acesso do piloto vale para todas as consultas e para as posições exibidas.

### Como a classificação funciona

O poder soma os níveis das habilidades principais habilitadas. Na configuração padrão, cada uma das 17 começa no nível 1. Um jogador com Espadas no nível 5 e as demais no nível 1 tem poder 21. Para aparecer no top é preciso ter XP positivo. Fundição e Salvamento usam a média das habilidades de origem. As quatro trilhas Pokémon usam progressão própria e continuam em `/skills pokemon`.

O XP acumulado desempata o poder geral e define a ordem de cada habilidade. Em empate de XP vem primeiro a atualização mais recente e depois a ordem estável do identificador do jogador. O chat mostra o nome do perfil online ou o último nome disponível no cache local do servidor. Se o nome estiver ausente, aparece “Jogador desconectado”.

As posições incluem perfis offline e podem levar até 30 segundos para refletir novas ações. Os comandos de leitura não concedem XP, gastam recargas ou emitem chaves. A equipe mantém o diagnóstico de banco separado em `/skillsadmin status`.

As referências comportamentais são [McTopCommand](https://github.com/mcMMO-Dev/mcMMO/blob/ad8444c2f394ee97c510acdfc7b23623885b071c/src/main/java/com/gmail/nossr50/commands/player/McTopCommand.java), [McRankCommand](https://github.com/mcMMO-Dev/mcMMO/blob/ad8444c2f394ee97c510acdfc7b23623885b071c/src/main/java/com/gmail/nossr50/commands/player/McRankCommand.java) e [McstatsCommand](https://github.com/mcMMO-Dev/mcMMO/blob/ad8444c2f394ee97c510acdfc7b23623885b071c/src/main/java/com/gmail/nossr50/commands/player/McstatsCommand.java) na revisão fixa do mcMMO.

## Validação de 27/12/2026

Os 293 testes automatizados passaram com SQLite e MySQL isolados. A consulta foi exercitada com 513 perfis, incluindo um jogador com duas habilidades na virada do lote SQL. Foram verificados os empates, o limite de nível, o filtro do piloto, o isolamento por escopo, os saldos pendentes e a retirada do ranking após zerar o XP.

Os 12 GameTests passaram em cada loader. O cenário `rankings` executou comandos com um jogador de teste conectado e 11 perfis offline. Verificou as mensagens entregues pelo servidor, a navegação por cliques no inventário e a manutenção do saldo. A primeira execução revelou que o GameTestServer pode iniciar sem cache de nomes. A consulta passou a aceitar essa condição. O teste usa conexão em memória. A avaliação visual no pacote completo continua pendente.

## Verificação manual pendente

1. Em ambiente isolado com dois perfis, testar escala automática e a maior escala possível. Conferir as fichas de Adestramento e Corte de Madeira e as bordas dos textos.
2. Conferir nível inicial, progresso parcial, habilidade em uso e limite. Comparar os valores do ranking com o comando. Fechar antes da resposta assíncrona e conferir que o menu não reabre.
3. Verificar clique direito, Shift, arraste, teclas numéricas, descarte e clique duplo. Conferir cursor, inventário e ausência de ações administrativas.
4. Conferir o estado de cada trilha com `/skills pokemon`. A integração de gameplay é independente deste painel.

## Troca coordenada

Antes da janela, conferir que o candidato contém o menu e todas as alterações Pokémon aprovadas. Se o master tiver avançado, reconstruir o JAR integrado com os parâmetros de build público, Cobblemon e Kotlin, repetir os testes e calcular novo SHA-256. Não instalar dois JARs de Skills. Durante a parada autorizada, guardar cópia do JAR e configuração vigentes, conferir o hash e substituir apenas o JAR. Preservar bancos e configurações. Aguardar a partida coordenada e validar versão, log e permissões. Em falha, restaurar o JAR e configuração guardados com o serviço parado.
