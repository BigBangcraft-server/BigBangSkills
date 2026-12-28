# Integração do pódio com o Retro

`/mctop` e `/mctop <habilidade>` tentam abrir o painel em Leaderboards 0.2.0. A rota do painel de habilidades pode usar `/mctop`. Números explícitos de página, console, `/skills top`, `/mcrank` e a ausência do adaptador continuam no caminho de chat. A admissão do Skills e a validação da habilidade precedem a abertura.

RankingView usa PlayerProgressService.rankings com o escopo SERVER/default e a mesma edição de /skills top, incluindo o cache de 30 segundos. Só oferece as habilidades principais ativas e o poder geral. O servidor filtra a lista de exclusões do Leaderboards e mantém a ordem relativa de todos os demais. Uma conta removida do pódio pode ter histórico no banco independente do Skills. As consultas e as permissões do Skills continuam sob controle desse mod.

O perfil HML26 Retro confere o inventário e os hashes em VitrinePack antes de liberar progressão. Instale o conjunto validado de Leaderboards e Skills na mesma janela, mantendo os outros pins e as configurações reais. Ao compor com outra alteração do Skills, valide novamente a versão, o hash e o contexto ativo no boot. Não substitua o Addons do servidor pelo JAR do cliente.
