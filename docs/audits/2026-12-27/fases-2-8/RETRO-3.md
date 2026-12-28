# BigBangSkills · candidato Retro 3

27/12/2026 · [Plano aprovado](https://chatgpt.com/space/page_2485a7b7e2c88191803dd6317f103944) · [Fase 1](../fase-1/README.md) · [Primeira rodada e procedimento de retorno](README.md) · [Segunda rodada](RETRO-2.md)

**Decisão de 8C · manter em homologação.** A montagem local preservou XP na troca de leitor. Faltam os tempos de iniciantes para decidir o multiplicador de combate e uma lança da montagem para concluir a prova com o item distribuído. A cópia de referência também precisa trazer o guia da licença para repetir o percurso sem preparação. Nenhuma alteração foi implantada em produção.

## Situação por entrega

| Fase | Resultado | Limite da evidência |
|---|---|---|
| 1A e 1B | Aprovadas no laboratório. [Referência anterior e contratos de XP](../fase-1/README.md) sobre `9824794`. | Repetir se mudar a composição do servidor. |
| 2A a 2C | Aprovadas nas cargas locais. Na primeira comparação, marcar 100 posições com 5 mil seções passou de 36,4818 para 0,1459 ms na mediana das medianas. A escrita agrupada e o registro durável de recarga passaram nas provas de recuperação. | Os [ensaios de persistência](persistencia.csv) e [recargas](recargas.csv) dependem do disco e do volume do destino. |
| 3A a 3C | Aprovadas nos cenários dos dois loaders. Combate e coleta compartilham as regras. A classificação da arma agora também é comum ao preparo e ao dano direto. | Eventos de outros mods podem cancelar ou substituir ações. |
| 4A a 4C | Aprovadas em cópias SQLite e MySQL. Os 347 requisitos tabelados e as seis habilidades restantes foram conferidos. Com 57.200 XP, Espadas passa do 5 Standard ao 40 Retro. Faltam 18.300 XP para recuperar Golpes Serrilhados. | [Prévia](../../../XP_SYSTEM.md) na cópia de destino antes de qualquer troca. O nível, o poder e os benefícios podem mudar. |
| 5A e 5B | Controles e aplicação única do multiplicador aprovados. Tempo de iniciantes pendente. Mantido 1×, inclusive após o desbloqueio. | Nenhuma tentativa natural registrada. |
| 6A a 6E | Preparo, efeitos, saques, projéteis e conversões aprovados nos cenários instrumentados. | Conferir restrições de cada item na [matriz](habilidades-retro.csv). |
| 6F | Cobertura documentada das 19 skills e das 81 habilidades. 18 efeitos têm teste direto nos dois loaders, 60 têm teste de regra no núcleo e três continuam bloqueados. | Falta uma lança do pacote. Lenhador e as duas passivas de cadeia seguem desativados até haver proteção por bloco. |
| 7A a 7C | Aprovadas nas provas de recibos, repetição após falha e consultas. [Índice de eventos Pokémon](abertura-pokemon.csv) e [ranking](ranking.csv) medidos. | Repetir sob concorrência e volume de destino. |
| 8A e 8B | Painel, entrega da licença e retorno verificados na cópia Fabric complementada. A rodada anterior inclui dois clientes e reconexão. | A Jornada completa, a partida em mundo representativo e as integrações indicadas na matriz continuam pendentes. |

## Candidato e testes dos dois loaders

Versão interna `0.1.0-hml.26-retro.3`, baseada no checkout local com alterações de trabalho. A [receita de compilação](README.md#8a-a-8c--interface-montagem-e-retorno) usa a versão acima. Fabric inclui a extensão do Cobblemon 1.8.4 e o contrato HML26. NeoForge é clássico. A instalação do Skills é só no servidor.

| JAR | SHA-256 |
|---|---|
| Fabric | `9c6aff305487853b29b01fd625f20adc07c15b6e87045bc04a29b444c2100562` |
| NeoForge | `a67463afd15e3fc2afe2a3264125f2fb5db3b9d925be154550bacfa909db1029` |

As duas compilações isoladas produziram os mesmos bytes. A primeira deixou um teste do MySQL sem executar. A repetição com banco descartável habilitado concluiu 337 testes, sem pular nenhum, distribuídos entre API (1), common (221), persistence-sql (80) e Fabric (35). Passaram também 70 verificações estruturais, 15 contratos de provedores, seis testes de análise do ritmo e o perfil de laboratório com 19 clássicas.

[240 execuções de GameTests](gametests-retro3.csv) · [104 observações de pilhas e desgaste](pilhas-retro3.csv). Cada série executa 30 cenários. Use `tools/gametest.sh --measure --offline` para Fabric e `tools/gametest.sh neoforge --measure --offline` para NeoForge. Troque `--measure` por `--pve3`, `--pve10` ou `--limits` para as demais séries. Os sufixos do CSV são `measure`, `three`, `ten` e `limits`. O último perfil altera os limites de saque e força a chance do último grau de Ímpeto. A falha SQL do cenário de recuperação de Fundição é deliberada e exclusiva do banco descartável.

### Tempo de tick

Cada célula resume 120 ticks em milissegundos, na ordem p50, p95 e p99. Nenhum dos 720 ticks dos servidores dedicados passou de 50 ms. Os arquivos `ticks.csv` estão no pacote de evidências.

| Novas marcas por tick | Fabric | NeoForge |
|---:|---|---|
| 0 | 0,1956 / 0,2987 / 0,5198 | 0,1566 / 0,1960 / 0,2301 |
| 1 | 0,1699 / 0,2728 / 0,5404 | 0,1498 / 0,2005 / 0,2255 |
| 100 | 0,2389 / 0,3443 / 0,4412 | 0,1939 / 0,2770 / 0,4207 |

Na HML26 completa, uma amostra de 100 ticks depois das ações mostrou 0,8 / 1,1 / 2,8 ms. Houve aviso de atraso de 2.040 ms na partida antes da conexão do cliente. A amostra curta não mede a partida ou a lotação do servidor.

### Lanças e preparação

Antes da correção, nos dois loaders, uma lança derivada de espada recebeu 0 dos 0,3844 XP esperados em Lanças e preparou Golpes Serrilhados. Os recortes anteriores estão em `gametests/antes-*.txt`.

`CombatWeapons` resolve primeiro o mapeamento explícito, depois o nome de lança e então a classe do item. A classificação em memória dura enquanto a configuração estiver ativa. `AbilityActivation` e os dois adaptadores conferem a mesma arma. Mantém-se a origem própria dos projéteis.

- `lab_iron_lance` é mapeada e `lab_iron_spear` é automática. Ambas herdam de espada e são registradas apenas no mod de teste. Os ataques geraram XP em Lanças, conservaram os 75.500 XP de Espadas e não prepararam Golpes Serrilhados por clique ou comando. A espada de ferro voltou a preparar a ativa.
- Com `--limits`, o golpe de força plena no nível 1.000 causou 3,2 a mais de dano que o do nível zero em alvos sem armadura. Ímpeto concedeu Velocidade III por 400 ticks. A chance de 100% vale apenas para a prova controlada.
- A ajuda distingue o comando imediato de Mineração Explosiva da janela de quatro segundos da Super Quebra. O teste de mensagens e o cliente conferiram os textos. O painel mostrou Chamado da Natureza bloqueado e Lenhador desativado. Em 960 × 640, o aviso para escolher o inicial pode cobrir parte de uma dica.

## HML26 · do guia à primeira quebra

O laboratório conferiu 105 JARs no servidor e 92 no cliente. Há uma única cópia de Skills no servidor. Em relação ao Retro 2, os 92 arquivos de cliente e os outros 104 JARs de servidor mantiveram os hashes. A base local trazia o mod de guias, mas faltava `guias.json` e a lista de NPCs estava vazia. A prova complementar usou os guias compatíveis com BigMonNPCs 1.3.2 e somente a pesquisadora P02, em cópia isolada. O servidor carregou 87 guias e um NPC. Os hashes dos insumos e as missões constam em `hml26/fixture.txt`.

A primeira tentativa foi interrompida na reconexão. O novo laboratório recebeu o perfil sintético desconectado com os 13 pré-requisitos já concluídos e a licença ausente. O Cobblemon avisou da falta de arquivos auxiliares desse perfil copiado. A prova abrange a conversa, o kit e o acesso às ações do Skills. Ela não mede a obtenção das insígnias ou o percurso inicial de um jogador.

| Ação pelo cliente | Evidência |
|---|---|
| Tentar minerar antes da licença, com Mineração em 50 | Pedra intacta, picareta sem desgaste, Super Quebra pronta e saldo de 75.500 XP. |
| Falar com a pesquisadora com 29 espaços ocupados | Pedido de oito espaços livres. Nenhuma mochila recebida. |
| Liberar espaço e conversar, depois repetir | Licença gravada, uma mochila e uma picareta. As duas contagens permaneceram em um após a segunda conversa. |
| Preparar e quebrar uma pedra na mesma sessão | Pedra removida, desgaste 2, 15 XP e ranking de 75.515. A recarga de 240 s mostrava 237 s na consulta. |
| Acertar um Larápio de teste com espada de ferro | Vida de 24 para 18. Saldo de 6 XP em Espadas. O laboratório voltou de Normal para Pacífico. |

### Conferência do retorno

Após a saída, o servidor informou zero operações pendentes, três gravações e zero falhas. O saldo de Mineração ficou na revisão 2 e o de Espadas na revisão 1. A exportação de BBC2 para BBC1 conservou o prazo da Super Quebra, `2026-12-28T02:15:16.567254610Z`. O leitor anterior `porto-menu.3` abriu com a extensão ativa e mostrou 75.515 XP no ranking.

O coordenador recebeu sinal 143 após o encerramento do banco e o salvamento dos mundos. A causa permanece indeterminada. A conferência independente em modo somente leitura confirmou integridade do SQLite, saldos, revisões, valores dos créditos, três identificadores distintos e ausência de arquivos pendentes. Os identificadores anteriores à primeira troca ficaram só na memória do processo interrompido.

Na primeira repetição, o comando de ranking chegou antes de o serviço de perfis confirmar a inicialização. O servidor já aceitava comandos e mostrou banco indisponível. A consulta foi recusada. Na tentativa seguinte, o coordenador esperou o estado operacional de `skillsadmin status`. O ranking então exibiu o perfil desconectado no nível 50 com 75.515 XP. Durante o encerramento, a amostra de threads mostrou `pool-5-thread-1` em espera temporizada depois do fechamento do banco do Skills. A pilha de espera não identifica quem criou o pool.

A segunda passagem usou outra cópia do banco já conferido. O candidato reabriu os dois saldos com os mesmos escopos, revisões e três identificadores de recibo. O leitor anterior exibiu 75.515 XP. Após o encerramento do banco, o arquivo SQLite estava idêntico byte a byte ao início da repetição. A recarga já tinha vencido nessa etapa. A prova do vencimento ativo é a da primeira exportação.

## O que falta para aprovar

1. Repetir a entrada e a Jornada no conjunto de arquivos previsto para a distribuição, com guia, NPC, progressão desde o início e os itens da montagem. Se houver lança, conferir o ID, a arma real e a classificação depois de um ataque e de uma tentativa de preparo.
2. Registrar em uma cópia de [tentativas.csv](tentativas.csv) as rotas anônimas em 1×, com Espadas partindo de zero. Incluir procura, tentativas sem encontros e desistências. Excluir pausas e outras atividades. A referência inicia em Pacífico e restringe criaturas. O Larápio invocado não fornece uma taxa natural de encontros.
3. Executar `python3 tools/ritmo-espadas.py tentativas.csv` e repetir com `--por-perfil`. A meta de 75.500 XP em 30 a 60 min equivale a 75.500 a 151.000 XP/h. Conferir a mediana, a proporção dentro da faixa, quem chegou cedo demais e quem não concluiu. Com menos da metade até uma hora, a meta falhou na amostra. Testar qualquer fator proposto também com outras armas, chefes, fazendas, projéteis e animais. Até lá, conservar 1× e todo o histórico.
4. Se a montagem ou o disco mudar, repetir os controles afetados antes de aprovar. O [procedimento de retorno](README.md#retorno-em-futura-janela-autorizada) inclui reconciliação, exportação das recargas e conferência dos ganhos recentes. A versão ativa permaneceu intacta.
