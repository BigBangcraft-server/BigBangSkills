# HML17 público com menu e Pokémon

O boot HML16 de 26/12 às 00h09 informou 240 IDs únicos, com 245 linhas de mods devido a dependências repetidas. A lista de 138 desconhecidos do laboratório HML14 incluía um observador de teste e não representa esse boot. O Fabric carregou Essentials 1628 e Addons porto.5 apesar dos nomes antigos dos arquivos. O índice de spawn registrou FTB ativo, uma regra e 2593 chunks.

O HML16 exigia que cada módulo, inclusive dependências, passasse por uma política de ambiente mínimo ou de provedor clássico. A segunda lista ainda não reconhecia 1628 e porto.5. O build público também rejeitava as flags experimentais e o gate RCT barrava qualquer participante, inclusive na batalha selvagem que deveria gerar o recibo. Criador só contava sinais com XP zero. A configuração habilitava apenas Pesquisador.

## Política de campo

O novo perfil requer marcador público, opção bigmon-field, acesso sem roster e inventário correspondente ao boot. O TSV guarda os 239 pares ID/versão externos à própria extensão. Mudança em dependência aninhada, remoção ou acréscimo bloqueia o perfil. As únicas variantes aceitas são provedores da matriz ResearchCoverage inicializados pelo gate. A versão de um provedor isolada não concede acesso.

* Essentials 1628, 1629 e 1630 têm o mesmo conjunto binário de regions e ModuleManager, SHA-256 agregado 2b8ae195d81872881bbd95f302d84bf005f6996e3870e863374c74cff5d1f7a4. Conferir novamente se o artefato mudar.
* Addons porto.5 e vitrine.1 compartilham Missions. A revisão porto.6 acrescenta a oferta diária e preserva permanentInventoryAvailable. Safari 0.1.2+vitrine.1 preserva restrict, active, server, config, protectedArea, inRun e inMenu.
* O gate clássico continua responsável por spawn, sessões, regiões e posições. BigBangEventos e CobbleEvents vetam o campo enquanto houver sessão ativa, inclusive para quem estiver fora do evento. Tower veta sessão e chefe. Falha de consulta veta a ação. A exceção à recusa de qualquer batalha vale apenas para a mesma batalha PvW individual conferida pelo adaptador, com veto RCT. Os caminhos clássicos continuam recusando todas as batalhas.
* Mods de batalha, NPC e spawn não fornecem recibos. Só valem os eventos de Cobblemon vinculados ao spawn PlayerSpawner do catálogo comum ou a eclosão Cobbreeding. O inventário não prova a geometria de Tower, nem certifica que todo mod de terceiros preserva a procedência. Conferir em jogo. O perfil mantém apenas as 14 espécies comuns do piloto para encontros naturais.
* O ovo precisa ser único na pilha e identificável no inventário principal, com timer negativo, PRE e POST síncronos de PokemonEgg.hatchEgg, pilha consumida e filhote próprio na equipe ou PC ao final do tick. A impressão de egg_info evita reutilização do mesmo conteúdo. Ovos distintos com conteúdo idêntico podem compartilhar o recibo. Não há prova de origem dos pais ou de posse durável após crash. Ação de eclosão vale 10 XP, até três por espécie ao dia, no máximo duas por minuto. O UUID do filhote não é serial do ovo.
* teste1 e teste2 permanecem no ledger separado de teste, sem resgate, apenas por scans e vitórias elegíveis. Manter keys.properties OFF. Reembolso, incubação e bônus de XP do Pokémon permanecem desligados.

## Troca coordenada

Não reiniciar. Em janela com o backend já parado, confirmar o manifesto SHA256SUMS do staging e os hashes da pasta backup. Conferir que a versão atual ainda é HML16, que há apenas um JAR Skills carregável, que não existe pilot-players.txt e que não há alteração concorrente. Preservar os bancos e todas as demais configurações. Mover o HML16 para fora de mods e copiar o JAR HML17 para mods e pokemon.properties para config/bigbangskills. Se alguma precondição mudar, reconciliar antes da troca. Para reverter com backend parado, retirar HML17 e restaurar apenas o JAR HML16 e pokemon.properties do backup.

No próximo boot autorizado verificar activeContext=true, ausência de falha no gate e /skillsadmin pokemon contexto <jogador> em campo e no spawn. Conferir /skills, as 19 clássicas, o olho Pokémon e /skills pokemon chaves com jogador comum em sobrevivência. Fora de proteção, escanear um comum natural com Pokédex, capturar fora de batalha, vencer outro selvagem de nível compatível usando golpe e eclodir um ovo. Comparar XP antes/depois, deduplicação, comparar IVs, atlas/rota, pulso e acampamento após atingir as condições. Conferir veto em atividade e ausência de saldo econômico.

## Evidência

Build Fabric Loom offline com Java 21, publicTestBuild=true, versão 0.1.0-hml.17-public, Fabric Loader 0.20.1, API 0.116.19+1.21.1 e Cobblemon 1.8.4+1.21.1. Foram aprovados 32 testes Fabric, 4 SkillCardTest e 59 verificações estáticas do loader. O teste sem Cobblemon instancia a extensão sem o mod. O inventário do boot foi comparado offline e os hashes de Cobbreeding, Tower e RCT conferidos com o servidor. Os testes de XP, cooldowns e chaves usam SQLite com eventos sintéticos. Não houve boot HML17 nem execução em jogo com jogadores nesta entrega.
