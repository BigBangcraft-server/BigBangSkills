# BigBangSkills HML6 para BigMonCraft

**Candidato de laboratório para Fabric 1.21.1.** Manter a curva e os saldos. Testar o perfil de coleta fixa de sete marcas antes de mexer nos multiplicadores globais. Nenhuma rota de chaves está instalada. A configuração de chaves só é lida pelo adaptador quando um coordenador o instancia. O mod não registra comandos de entrega.

## Como reproduzir e configurar a progressão

1. Copie a configuração para um laboratório, faça backup do banco e pare o servidor de teste. O primeiro início gera os arquivos em `config/bigbangskills/`. Edite as chaves existentes. Um arquivo parcial pode ser completado e regravado pelo leitor. Use ponto decimal.
2. Em `skills.properties`, preserve `experience.curve=LINEAR`, base 1020, incremento 20 e multiplicador global 1. O XP acumulado para o nível L é 11.300n + 1.000n(n−1), com n=L−1. Níveis 2, 5, 10 e 25 exigem 11.300, 57.200, 173.700 e 823.200 XP. Alterar curva ou teto recalcula níveis ao carregar. A opção EXPONENTIAL usa 2000 + 0,1 × i^1,8 arredondado para baixo por nível retro. Não migrar saldos para experimentar.
3. Para testar apenas a pesca de bacalhau, altere `fishing|cod=100` para `fishing|cod=150` em `skills/actions-xp.properties`. Para uma profissão inteira teste `skill.fishing.xp_multiplier=1.5` no arquivo principal. Use um ajuste por rodada. Juntos os fatores produzem 225 XP. Salmão, baiacu e peixe tropical já pagam 600, 2.400 e 10.000, portanto prefira o primeiro ajuste. Em mineração e madeira, as tabelas explícitas de bloco têm precedência sobre ações. Exemplo em `skills/mining-xp.properties`, `minecraft:iron_ore=900`. Drops possuem tabelas próprias. Não presuma equivalência entre IDs de namespaces distintos.
4. Reinicie. Confira `/skills`, `/skills mining`, `/skills top mining` e, com operador de nível 2, `/skillsadmin status`. O reload verifica runtime e banco sem reconstruir a configuração de jogo. Uma mensagem pode aparecer antes do commit. Confira fila, falhas, desconexão e novo login. Para voltar, restaure configurações e JAR compatíveis. Não reverta saldos válidos nem apague recibos pendentes.
5. Para reproduzir as matrizes com Java 21, a partir da raiz, compile `:common:classes` e `:api:classes` e execute `bash tools/audit.sh docs/hml6`. Para testar alterações sem recompilar o mod use `bash tools/audit.sh /tmp/resultado /copia/da/config/bigbangskills`. O leitor pode criar ou completar arquivos nessa cópia. O simulador usa regras base, sem bônus aleatórios, limite de atividade, redutor, PvP ou telemetria de produção. A política de chaves é comparada em cenários próprios fixos.

## Catálogo e paridade

- [Matriz de 81 habilidades](matrix-81.csv) com nomes PT-BR e inglês, 8 ativas e 73 passivas, 353 limiares, recarga efetiva, flags e teto. [Ações](actions.csv) contém 466 parâmetros de experiência e as tabelas de bloco. [Fórmulas](formulas.csv) lista 275 constantes, incluindo chances por rank, limites, multiplicadores e durações. Um fator de dano não é XP independente.
- Jogadores podem consultar o perfil e solicitar ativação. O comando administrativo exige nível 2. Não foi demonstrada integração com permissões por sub-habilidade, regiões ou equipes. `skill.<id>.enabled`, `.pvp`, `.pve`, `.abilities_enabled` e `experience.pvp_rewards` têm escopos distintos. A flag de ativas não desliga passivas. Uma regra declarada na matriz não comprova todos os caminhos de efeito.
- `skill.<id>.level_cap=0` deixa a primária sem teto. Duração 0 usa 2 + piso(mínimo(nível,50)/5) segundos. Recarga configurada em 240 preserva o catálogo de sete ativas com 240 s e Blast Mining com 60 s. Para impor 240 inclusive em Blast use `skill.mining.ability_cooldown_override_seconds=240`. Exemplo de teste no nível 5, `/skills ability mining super_breaker`. Os ranks e as traduções são recursos internos do JAR. Os arquivos externos permitem calibrar fórmulas e XP, sem editar os ranks.
- A revisão V3 do [mcMMO ad8444c](https://github.com/mcMMO-Dev/mcMMO/tree/ad8444c2f394ee97c510acdfc7b23623885b071c) mediu 466 valores, 75 listas Standard e 8 recargas iguais, além de 63/64 verificações selecionadas. Seis listas locais extras são roll, daze, hylian_luck, shroom_thumb, second_smelt e block_cracker. A referência usa teto de duração 100 e nível inicial 0 com boost inicial. Aqui o teto continua 50 e o início 1, sem boost equivalente comprovado. Corrigida a tabela de referência. A comparação histórica não equivale a um teste de tempo em Paper.

### Revisão por skill

| Skill | Unidade para calibrar e risco principal |
|---|---|
| acrobatics | Queda de 4 blocos sem botas vale 600. Intervalo de 5 s após teleporte sobrevive à reconexão na JVM. Auditar quedas repetidas e troca de mundo. |
| alchemy | Etapa 1 vale 666 por frasco. Verificar autoria de cada etapa, funil e coautoria. |
| archery | Distância e força alteram o dano convertido em XP. Comparar disparos com a mesma carga e distância. |
| axes | Medir dano efetivo e excluir dano secundário duplicado. Verificar equipe e armadura. |
| crossbows | Contar alvos efetivos, verificar multidisparo e troca de item. |
| excavation | Terra natural vale 40. Controlar blocos colocados, tesouros e quebra em área. |
| fishing | Alternar locais. O motor recusa intervalos abaixo de 20 ticks e a décima captura estacionária no padrão. O anzol vanilla não prova atividade manual. |
| herbalism | Trigo maduro vale 50. Evitar crédito por imaturo, colheita em veículo e replantio imediato. |
| maces | Separar dano de queda e impacto. Verificar absorção e teto por ataque. |
| mining | Ferro natural vale 900. Testar Silk Touch, Fortune, explosão e pistão em separado. Sem chave por bloco preparado. |
| repair | Durabilidade restaurada / máxima × base × material × item. Um reparo 85/250 de ferro com fator 1 vale 850. |
| salvage | Média inteira de repair e fishing. Sem XP próprio. Validar entrega em inventário cheio. |
| smelting | Ferro bruto vale 25 distribuído em duas partes de 12,5 para mining e repair antes dos modificadores. Não somar um terceiro saldo. |
| spears | Falta comprovar item nativo. Excluir da projeção e das chaves. Não validar com um graveto como substituto. |
| swords | Dano real e Ruptura precisam de testes de área e equipes. |
| taming | Lobo novo vale 250 em ambiente liberado. Verificar dono, invocação e distância. |
| tridents | Separar arremesso, corpo a corpo, retorno e alvo molhado. |
| unarmed | Testar desarme sem perda ou duplicação em inventário cheio. |
| woodcutting | Carvalho natural vale 70. Conferir procedência e cadeia. Nenhum crédito de chave por cópia de drop. |

### Ritmo de sessões

[57 cenários](progress-57.csv) usam início exato dos níveis 1, 5 e 25. Cada linha representa uma hora dedicada, sem somar as profissões. A coluna de minutos até 5 recomeça no nível 1. Para os casos de combate, 20 de dano efetivo em zumbi natural × 2 resultam em 40 XP sem modificadores. Não extrapolar para todo o pack. As derivadas e a lança sem item confirmado usam NA.

| Atividade | Ações por hora, iniciante / intermediário / veterano | Minutos simulados até o próximo nível |
|---|---|---|
| Ferro | 30 / 60 / 90 | 26 / 22 / 44 |
| Carvalho | 300 / 600 / 900 | 32,4 / 27,6 / 56,5 |
| Bacalhau | 90 / 150 / 210 | 75,3 / 77,2 / 169,4 |

O contraste entre 26 minutos para ferro e 850 para o cenário de espada justifica medir a composição do combate antes de alterar o multiplicador global. A simulação usa ação legítima hipotética, sem percursos observados. Recalibre por tipo de ação com mediana e p90 de 100 sessões de uma hora por perfil, separando deslocamento, inventário, ociosidade e fontes de bônus. Para atingir T minutos no mesmo percurso use multiplicador atual × minutos medidos / T. Repita a simulação, confira arredondamento por ação e teste no jogo. Não derive chaves de XP.

### Proteções e limites residuais

O redutor opcional em `diminished-returns.properties` inicia desligado. Experimento conservador com `enabled=true`, `interval_minutes=10`, `threshold.mining=20000` e `guaranteed_minimum_fraction=0.05`. A janela fica ancorada na primeira ação, sem expiração por coleta de lixo de UUID. A memória desse redutor, o bloqueio de teleporte e as recargas não sobrevivem ao reinício. Testar máquinas, macro e farms antes de adotar. Defesa contra spam de chaves usa recibos, janela e cotas duráveis.

O cache de perfil agora conserva a intenção de saída durante flush e drena a fila antes de reconectar. A via comum rejeita ADMIN e divergência de escopo. Ajustes administrativos próprios exigem precisão compatível com DECIMAL(20,4). O comando de nível recusa valores acima de 100.000 para conter custo da curva exponencial. Validar valores extremos e concorrência administrativa entre nós antes de operação em rede. O livro de XP continua por delta. Repetir a mesma ação com outro ID de delta pode ainda somar XP. A proteção de recompensas usa a raiz causal separadamente.

Ver [contrato de chaves físicas](KEYS.md) para compatibilidade e recuperação.
