# HML12 · piloto de campo com créditos de teste

**Somente laboratório.** O JAR precisa de revisão independente, CI e E2E antes de qualquer instalação. O painel de consulta pode funcionar mesmo com o jogo bloqueado. Não instalar uma versão que só ofereça observação quando o objetivo for progressão em jogo.

## Controle do piloto

Compilar o Fabric com `-PpilotBuild=true -Pmod_version=0.1.0-hml.12-pilot`, as duas propriedades de Cobblemon 1.8.4 e Kotlin, Loader 0.20.1 e API 0.116.19+1.21.1. O JAR tem o recurso `bigbangskills-pilot.marker`. A versão terminada em `-pilot` também exige o rol, inclusive se o recurso faltar. O build comum conserva a política anterior quando não há arquivo de piloto.

Em `config/bigbangskills/pilot-players.txt`, um UUID canônico por linha e até quatro distintos. Linhas em branco ou iniciadas com # são ignoradas. Ausência, repetição, symlink, formato inválido ou excesso fecham o acesso do piloto. Uma lista vazia não autoriza ninguém. O operador deve validar a identidade no backend. Não conceder OP ou mudar a whitelist do servidor. O gate das ações, o carregamento do perfil Fabric e os comandos do jogador exigem autorização da lista. Alterações administrativas de XP, nível e reset ficam fechadas no piloto.

## Configuração no laboratório mínimo

Usar apenas Minecraft, Loader, Fabric API, Language Kotlin, Cobblemon e este mod. Arquivo `config/bigbangskills/pokemon.properties` de exemplo nos arquivos de teste. A habilitação de créditos exige uma lista restrita. Créditos só podem vir de modo ativo, contexto elegível, jogador autenticado na sessão e em sobrevivência, prova de origem do evento, autorização do ator e do alvo e decisão positiva do ledger da ação. O gate clássico continua obrigatório. O modo de observação e o contexto não coberto não autorizam crédito.

- Pesquisador usa o scan nativo de indivíduo selvagem natural com vínculo de encontro, espécie, Pokédex, distância e linha de visão. Uma raiz por jogador e Pokémon.
- Treinador usa vitória nativa de campo, oponente natural, participante próprio, ação efetiva e verificação de nível. Uma raiz por batalha e jogador, com controle adicional de presa. Testar se a entidade do derrotado ainda existe na confirmação. Na falta dessa prova o candidato recusa.
- Caçador, Criador, Pulso, incubação, eclosão, reembolso, bônus, rota, acampamento, comparação e pistas ficam desligados no perfil de ensaio. Não há chamada ao provedor V3 ou Essentials. Nenhum prêmio físico, item, resgate, transferência ou efeito econômico.
- As versões adicionais em `ActivityContexts` são apenas vetos por sinais positivos. Mesmo quando os sinais são negativos, o estado continua desconhecido. A lista de compatibilidade do controle clássico não foi ampliada só por igualdade de assinaturas. Falta prova dos limites, prontidão e saída. BigBangEssentials 1625 não oferece método público equivalente à consulta geométrica por ID do BigBangRegions. Não inferir perímetro por FTB ou por efeitos de fome e colisão.
- A tela `/skills pokemon chaves` mostra o saldo do próprio jogador e o resto de marcas. O título de consulta não atesta permissão de jogo. Use também `/skills pokemon` e, com a permissão administrativa, `/skillsadmin pokemon contexto <jogador>`.

## Política e auditoria

A tabela `pokemon_test_event` é separada dos saldos econômicos, no mesmo arquivo SQLite das ações Pokémon para incluir decisão e XP em uma única transação. A chave única de origem referencia `pokemon_action.root`. A decisão é criada no primeiro processamento, sem geração retroativa ou nova contagem em replay/conflito. O arquivo é `bigbangskills-pokemon.sqlite` na raiz do mundo. Falha na gravação desfaz ambas as inserções. Uma falha antes do commit não garante reenvio do evento pelo Cobblemon.

A política `field-7-v1` soma uma marca por minuto UTC distinto e crescente, compartilhada entre as duas fontes por jogador. Cada sete marcas dão um crédito. A cada quatro créditos o quarto é `teste2` e os demais são `teste1`. Limites de 18 por dia e 126 por semana, calendário de São Paulo com semana iniciada segunda. As marcas restantes atravessam a virada. A fonte que completa a série recebe a atribuição do crédito. O jogador nunca informa o evento. A política não mede tempo de login.

### Exportação operacional sem escrita

Em cópia consistente com o rol do período, execute

```sh
python3 tools/test_key_report.py copia.sqlite pilot-players.txt --context field > metricas.csv
```

Use `--context blocked` para identificar um período inteiramente bloqueado. Não misture períodos de coberturas distintas. O arquivo de saída contém UUIDs e é restrito à administração. O relatório abre a SQLite por `mode=ro` e `query_only`, confere a chave estrangeira e recalcula todas as decisões. Divergências cancelam a saída. O cenário de oito marcas roda somente no relatório, sobre os mesmos recibos em ordem de gravação, recalculando limites. Os totais por fonte e a linha total são alternativas de leitura, não somar ambos.

Os segundos até o primeiro crédito partem da primeira oportunidade daquela linha. Campo vazio significa que ainda não houve crédito. As colunas de exclusão distinguem raiz inválida, XP negado, atraso, mesmo minuto e limites. Eventos descartados antes do SQL, como um local protegido, não geram recibo. Não extrapolar zero para essas tentativas. Minério sem origem comprovada, pesca manual sem prova, píer AFK, Dungeon sem liquidação autoritativa, captura e eclosão aparecem em linhas não instrumentadas. Não há concessão por XP agregado, chat, ticket ou entrada em atividade.

### Aceitação

Confirmar com duas contas que apenas a listada recebe menu e progresso. Repetir com arquivo ausente, corrompido e cinco nomes. Em laboratório mínimo testar scan e vitória reais, repetição, nenhuma chave após seis minutos e uma após sete, reinício e consulta. Em pack de provedores extras cobrar bloqueio de todas as vantagens em UNKNOWN, arena, bordas e dimensões. Qualquer resultado positivo fora da lista, em área bloqueada ou sem prova impede ativação.
