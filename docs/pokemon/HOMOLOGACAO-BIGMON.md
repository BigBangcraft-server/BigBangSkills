# Homologação das skills Pokémon no BigMonCraft

Em 30/12/2026, a réplica usou os 104 mods do servidor e os 92 JARs do cliente Technic 1.0.25, com Minecraft 1.21.1, Fabric Loader 0.20.1 e Cobblemon 1.8.4. Para testar o BigBangSkills, o único JAR substituído foi o do próprio mod. Uma rodada posterior trocou também o Gyms para testar a correção de acesso às raids. O teste usou mundo novo, conta descartável, Velocity, MySQL e SQLite em rede privada. A implantação ocorreu na parada regular do dia seguinte.

## O que foi reproduzido

- As versões foram lidas de `fabric.mod.json` após a conferência de SHA-256. Alguns nomes de arquivo ainda indicavam versões antigas. A réplica precisou da regra do Fabric Loader para Jornada com Gyms 0.5.12, dos datapacks globais, das rotas e da configuração dos guias. O índice de chunks antigos foi inicializado vazio para o novo mundo.
- Foram mantidos os arquivos de regras das missões e de pesca, além do perfil de campo. A conta começou sem a licença do Porto. O ensaio habilitou no laboratório as três extensões, os fósseis, a captura em batalha, a pesca, o Poké Snack e a restauração. O [perfil de referência](pokemon.properties) continua com as opções experimentais indicadas no arquivo.
- O piso de grama e o trecho de água foram preparados no mundo de teste. Algumas rodadas usaram pesos de encontro específicos. A verificação final de captura com o candidato 4 usou as tabelas de encontro do pacote, sem mod auxiliar. Os encontros vieram do spawner e do bloco do Cobblemon. As posições foram estabilizadas para apontar a câmera e acompanhar o mesmo indivíduo. Este ensaio mede atribuição de XP e proteção, sem estimar a frequência natural de encontros.
- O cliente foi operado em display privado com o título personalizado do FancyMenu. As verificações incluíram tela, mensagens, objetivos do Addons, diagnóstico do servidor e consulta aos registros de progresso. O cliente e o servidor não precisaram de alterações no protocolo.

## Resultado por cenário

| Exercício | Evidência |
| --- | --- |
| Criador e Jornada | Três ovos com criptografia habilitada no Cobbreeding 2.4.1. Os comandos do produtor forneceram os ovos e adiantaram a eclosão. Eevee, Pikachu e Bidoof entraram na equipe. Os recibos registraram 10, 10 e 0 XP no mesmo minuto. O objetivo Berçário avançou. |
| Píer | A Vara do Porto do BigBangFishing 0.3.6 iniciou uma sessão e entregou um peixe ao cesto. Nenhum recibo de Pescador Pokémon foi criado pelo peixe virtual. A pesca com Poké Rod tem um teste próprio na [validação anterior](VALIDACAO.md). |
| Paleontologia | Montagem em jogo, inserção do Fóssil Hélice, alimentação com maçã dourada encantada e retirada com Poké Bola. O tempo foi acelerado pelo relógio do servidor. O Cobblemon entregou Omanyte. O diário e o banco mostraram um selo, sem XP de pesquisa. |
| Enxame | O enxame abriu entre o lançamento e a conclusão da captura de Eevee. A inscrição foi confirmada. A Jornada registrou a captura e o Caçador não recebeu XP. O cancelamento liberou o campo. |
| Inscrições do BigBangEventos | Em duas capturas de Rattata, o laboratório abriu uma inscrição após o lançamento, com atrasos de 0,55 s e 3,5 s. O Addons registrou as duas no estudo do tipo Normal. A rota foi negada e não houve recibos de Caçador para Rattata. Após o primeiro cancelamento, um Butterfree de Poké Snack rendeu 18 XP de pesquisa e 12 de captura. O campo também voltou após o segundo cancelamento. |
| Recarga de chunks | Com o candidato 2 a marca estava no arquivo e o registro no SQLite, mas a entidade voltava sem a associação. Com o candidato 3, descarregar e recarregar preservou os UUIDs e as origens de Electrike natural e Eevee de Poké Snack. Cada um gerou um recibo de pesquisa de 18 XP e um de captura de 12 XP, com o mesmo identificador de Pokémon nos dois. |
| Jornada | A missão Muitos caminhos foi concluída. O Addons registrou os objetivos de coleção, Eevee e estudo do tipo Normal. A campanha pediu o passeio inicial antes de avançar a primeira captura. A conta sem licença ficou restrita à região do Porto. |
| Torneio | Uma posição de arena foi definida pelo comando do provedor. Dentro da arena o contexto ficou bloqueado e a rota de Eevee foi recusada. Fora dela a mesma consulta retornou um habitat. |
| Torre | A API do Battle Tower confirmou a equipe e iniciou a sessão de batalha. O cliente exibiu o turno 1, o provedor indicou proteção e o servidor reteve o XP. Após desistir, o contexto voltou a campo. |
| Inventário temporário | Na rodada complementar com Parkour, a inscrição foi aberta, o jogador entrou e os três diamantes de controle saíram do inventário. Ao cancelar, voltaram os três e o contexto voltou a campo. |
| Ginásio e Liga | Uma ferramenta de laboratório montou um estado de luta no provedor de ginásios e, separadamente, a marca de inventário temporário da Liga. Em cada caso a verificação passou de livre para bloqueado e voltou a livre. |
| Raid | A fila vetou a skill. O Addons recusou uma inscrição sem sessão válida. Nos cristais de duas e três estrelas, uma conta sem licença gastou uma chave por entrada e concluiu Dentro do cristal mesmo sem conseguir viajar. O diagnóstico manteve o bloqueio das skills. A seção seguinte descreve a correção. |

## Licença, raid e resgate de missão

A versão de referência do Gyms recusava a mudança de dimensão só depois de o Raid Dens confirmar a participação e de o Addons gastar a chave. Na repetição, o servidor carregou o [BigBangGyms corrigido](https://github.com/BigBangcraft-server/BigBangGyms/commit/2171b02), compilado a partir da linha principal. Os outros 103 mods de servidor e os 92 JARs do cliente tiveram os mesmos hashes da rodada anterior. Os 96 testes do Gyms passaram. O novo JAR conserva a versão 0.5.12 e tem SHA-256 `0e8a42da21d3ea14ddb0f0c9f8426b947e86b589f0cb4b3bf479df2bb3a7e728`. Confira também as demais mudanças da linha principal antes de substituir o Gyms de uma instalação existente.

1. Sem licença, o jogador em sobrevivência clicou no cristal de cinco estrelas com duas chaves de nível 5. Recebeu a orientação sobre a licença, conservou as duas chaves e continuou em campo. A missão de raid não avançou.
2. O teste usou `bmamissions marco` nas etapas de conversa, circuito, dungeon e Safári. A abertura do diário, a captura de Wooloo e o resgate ocorreram pelo cliente. A captura recebeu 12 XP, concluiu o objetivo da primeira captura e liberou a graduação Aprendiz. Em **Jornada → Prêmios → Resgatar**, a recompensa de cinco Poké Bolas foi entregue. O objetivo passou a resgatado e o recibo de Caçador permaneceu único.
3. Com a licença registrada, o jogador viu o guia e entrou duas vezes no mesmo cristal. Cada entrada gastou uma chave. A verificação por `execute at` e `if dimension` confirmou a dimensão de raid. A missão Dentro do cristal foi concluída uma vez. A rota ficou bloqueada nas duas visitas. O botão **Sair** devolveu o jogador ao campo sem gerar XP. O laboratório usou Shift direito para manter o cursor da raid ativo.
4. O caminho **Celular → Skills → Pokémon** abriu as sete fichas no cliente distribuído. O painel e o banco concordaram nos saldos finais de Caçador e Criador, com 12 e 30 XP.

## Carga na réplica

O servidor recebeu quatro lotes de 40 consultas de diário para um jogador conectado. Cada lote alternou Caçador, Criador, Pesquisador e Treinador. A tabela `pokemon_action` recebeu históricos sintéticos temporários antes de cada lote. Nos três últimos também houve uma eclosão. As 160 respostas chegaram ao cliente. O diagnóstico mostrou fila vazia na segunda leitura de cada lote, cerca de 0,7 s depois do envio, e zero falhas. O histórico com 50 mil ações na mesma conta atingiu o nível máximo de Criador. A eclosão de Eevee recebeu zero XP nesse cenário.

| Ações sintéticas | Contas no histórico | Fila na primeira leitura | Tick p95 | Tick p99 |
| ---: | ---: | ---: | ---: | ---: |
| 1.000 | 1 | 39/256 | 7,4 ms | 13,5 ms |
| 1.000 | 101 | 34/256 | 4,3 ms | 14,1 ms |
| 50.000 | 1 | 39/256 | 5,0 ms | 13,4 ms |
| 50.000 | 101 | 36/256 | 5,9 ms | 16,2 ms |

Os percentis vêm de `tick query` ao final de cada lote, numa janela de 100 ticks. O número de contas indica a distribuição do histórico. Não há estimativa de capacidade simultânea. Após a remoção das linhas sintéticas, a última operação indicada levou 429 ms. O SQLite passou em `quick_check`, a fila ficou vazia e a exportação após a parada preservou os cinco recibos do ensaio. A medição não isola a latência de transações individuais.

## Repetição e critérios

1. Compare os manifestos do servidor e do cliente antes de ligar a réplica. Use um mundo isolado dos jogadores, inicie todos os processos com o lançador de Minecraft do laboratório e espere `adapter=1.8.4 activeContext=true`.
2. Use `/skillsadmin pokemon contexto <jogador>` em campo, durante o cenário e após sair. Para diferenciar o crédito da Jornada e o da skill, confira a mensagem da missão, o diário e a tabela `pokemon_action`. Uma ação recusada por proteção não deve virar recibo. Um limite de frequência pode produzir recibo de zero XP.
3. Para recarga, registre os UUIDs da entidade e do Pokémon, a espécie e a marca `bigbangskills:source`. Confirme `pokemon_origin` antes de afastar o cliente. Remova o carregamento forçado, confirme `execute unless loaded` e a ausência dos alvos. Volte e confira os dois identificadores e as origens antes de usar a Pokédex e lançar a bola.
4. No SQLite do mundo descartável, verifique a dupla por indivíduo. A soma esperada para uma primeira ficha e a primeira captura válida sem bônus é 30.

```sql
SELECT o.species, a.subject, a.skill, count(*) AS recibos, sum(a.xp) AS xp
FROM pokemon_origin o JOIN pokemon_action a ON a.subject = o.pokemon AND a.species = o.species
WHERE a.skill IN ('hunter', 'researcher')
GROUP BY o.species, a.subject, a.skill
ORDER BY o.species, a.subject, a.skill;
```

## Artefato e regressão

O candidato final do BigBangSkills é `bigbangskills-fabric-0.1.0-hml.26-retro.pokemon.4.jar`, compilado em `48bd694`. SHA-256 `30a89712c704e1cbebdfbae841218e2862c8439e59892d932910effe04ab24c8`. O JAR tem a entrada Fabric de servidor e o marcador de teste público. A ferramenta de simulação dos provedores ficou fora dele.

- 369 testes aprovados, sendo 1 da API, 222 do núcleo, 65 de Fabric e 81 de persistência. Os dois testes condicionados ao MySQL foram exercitados na repetição dos 81 com o banco descartável.
- 34 GameTests Fabric e 32 NeoForge aprovados.

## Alcance da validação

- O servidor usou Essentials 1691, Addons `0.8.22+porto.galeria.votes.7.avisos.1.caixa.1`, Raid Dens 0.14.6 e Gyms 0.5.12. Os 22 datapacks globais foram conferidos. O ensaio preservou o perfil do pacote e usou `allow-flight=true` na réplica para evitar expulsões enquanto o cliente carregava os recursos. A conta em sobrevivência não recebeu voo para interagir com o cristal.
- As rodadas de recarga e de estados dos provedores usaram uma ferramenta adicional de laboratório. A segunda também carregou o módulo Parkour. Os testes finais com inscrição genérica e cristal usaram os mods do manifesto sem esses auxiliares.
- A pesquisa e a captura foram verificadas por amostragem. A montagem com os provedores não foi usada para capturar cada espécie ou forma. O ginásio teve o estado de combate preparado. O torneio foi verificado por perímetro. Restam o duelo completo de ginásio, o torneio completo com vários jogadores e a vitória sobre o chefe da raid.
- O registro do pacote contém avisos de dados de entidades e erros na leitura de dois avanços, `toms_storage:unlock_redstone` e `cobblemonextrastructures:sprout_tower`. A rede isolada não alcança a autenticação externa. Os cenários descritos conseguiram iniciar e concluir nas condições indicadas.

## Ativação em produção em 31/12/2026

Na parada regular das 00h05 de Brasília, com o servidor vazio e o salvamento confirmado, foram instalados os dois JARs identificados pelos hashes deste relatório. O backup incluiu os binários anteriores, configurações, dados de jogadores, dados do Cobblemon e os bancos de Skills e Gyms. A ativação preservou as regras de chaves e as opções existentes.

O perfil de produção mantém as quatro skills originais e ativa `evolutionist`, `pokeangler` e `bond`. Também habilita `fossils`, `battle-capture`, `snack-encounters`, `restore-wild` e `fishing-encounters`. A amostra de configuração para os primeiros ensaios continua com opções mais conservadoras.

O Fabric iniciou com `mode=ACTIVE adapter=1.8.4 activeContext=true`. O Gyms confirmou os 54 treinadores da série. O backend respondeu ao protocolo do jogo pelo host do proxy e o diagnóstico de Skills indicou zero falhas e zero operações pendentes. Os três bancos passaram na verificação de integridade. A comparação com o backup confirmou a preservação dos 455 recibos anteriores.

O mod cria as novas tabelas na primeira operação Pokémon. O ensaio de criação foi repetido duas vezes em uma cópia em memória do backup, sem alterar os recibos. Os testes com jogador e as interações pelo celular foram feitos na réplica. A verificação em produção cobriu a inicialização, a rede e a integridade dos dados.
