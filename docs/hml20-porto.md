# HML20 • conjunto Porto com Essentials 1641

Candidato de servidor. Usar os sete JARs juntos. O lançamento depende da coordenação da janela e da disponibilidade do cliente Porto. Não combinar HML19, o Addons genérico ou builds Pix de laboratório. O cliente 0.8.18+porto.vitrine.1 é separado e não entra em mods do servidor.

O boot isolado de 26/12 carregou os 241 IDs esperados, sem divergência nos 240 externos. O adaptador Cobblemon 1.8.4 registrou activeContext=true. O console confirmou Database HEALTHY com SQLite e a região FTB de teste carregou uma regra e um chunk. O laboratório foi encerrado normalmente. O teste usou mundo descartável, rede isolada, override local de Jornada Mapa para Gyms, configuração de laboratório, exclusão sintética de ranking e sem jogadores. O log teve erros de receitas e avanços de terceiros, inclusive Supplementaries, Tom's Storage e Cobblemon Extra Structures. Não houve falha de boot do Skills. Não é prova de XP, venda, entrega de chaves ou ranking em jogo.

As 33 classes de protocolo coincidem. O cliente final só altera fabric.mod.json em relação ao cliente de atlas corrigido. O índice de regiões e as dependências internas de 1641 são iguais aos de 1636. O teste direto do HML20 aceitou os seis hashes e recusou o Addons genérico de mesma versão. Passaram 36 testes e 59 verificações estáticas. O SHA do inventário usa linhas ID=versão ordenadas em UTF-8, terminadas em LF.

## Procedimento para a janela

1. Com backend já parado, verificar SHA256SUMS, conferir um só arquivo por ID, guardar cópias da instalação e configurações vigentes e preservar bancos e recibos. Conferir exclusões reais em bigbangleaderboards.json, versão do cliente, override de Jornada Mapa e configuração do TAB. Não executar os instaladores anteriores de TAB ou Skills em sequência sobre este pacote.
2. Substituir os sete IDs em conjunto, retirando duplicatas das raízes de mods carregáveis. Mesclar somente os arquivos de configuração pertinentes. Preservar as 19 clássicas, manter keys OFF, sem pilot-players.txt. Manter gems.sales e gems.pixSandbox desligados, sem wings.trialPlayer. Manter packages com enabled e approved falsos e safari com enabled falso. Loja por saldo depende de autorização à parte. Não ativar benefícios ou vendas.
3. No boot coordenado conferir os hashes, 241 mods, ClassicGate, regiões reais, activeContext=true e banco saudável. Com jogador comum conferir menu, TAB, contexto no spawn e em campo, XP nas quatro ações e veto nas atividades. Verificar /ranking e as exclusões. Se houver divergência, não contornar a proteção.
4. Para retorno, com o backend parado, restaurar conjuntamente HML18, Essentials 1629, Addons porto.5, o mesmo quarteto e configurações correspondentes. Preservar bancos atuais. Se a instalação anterior ao lote ainda era HML16, o retorno literal exige o backup obtido antes da troca. Não restaurar dados econômicos antigos.

## SHA-256

```text
3239c1e1caebfbd472de5ccc5368c620aa81d12c85e657843be8b23a64f23ab1  mods/big-minecraft-addons-0.8.17+vitrine.2-server.jar
083e31d4e3edff5f1e897db548108a11e860ca4fb161c6341f9dc526d6989148  mods/bigbangdungeon-1.7.5.jar
5814376d76035f28a8bce4364585a91f80431bbe8a40be1670a3647e53cfa931  mods/bigbangessentials-fabric-1.0.2.6+build.1641.jar
d0ab60ec4713c59edb8c847ddd33c36dbab2775a9de10a659ae81f3932344f67  mods/bigbangfishing-0.3.6.jar
b00c2526bcc182a1dcd6c54352cf1c81055c18211083fae94e4254c4a8f659c8  mods/bigbangleaderboards-0.1.0.jar
9236b74d9b0cea3eaf03975906f79ea2accbe787d6695a39183be4a08af87e6e  mods/bigbangsafari-0.1.4.jar
36f2826dc88a2a01b0a8da1fcd6eb40bf14f521418e9f3a9d567573e1d00f944  mods/bigbangskills-fabric-0.1.0-hml.20-public.jar
9cf9185a702368540414d10a0623a725760a0bc6d8cacfddee063b137472e687  inventario-externo.txt
44e477f051b29da317af1450e98d35bc7bce458875002e2384fc1cd5cb1bef31  config/bigbangskills/pokemon.properties
7e88f4b3e988fff8ffc15849076e6d9821024417c09f613cd88352f90aa593b5  cliente/big-minecraft-addons-0.8.18+porto.vitrine.1.jar
```
