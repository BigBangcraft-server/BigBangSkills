# Sistema de XP

## Regras em homologação em 27/12/2026

O saldo de cada perfil, escopo e habilidade principal é o XP acumulado. O carregamento reconstrói o nível pela curva selecionada. Um perfil carregado sem XP tem nível e poder zero em Retro. Um perfil em carregamento ainda não oferece um saldo. A troca de escala, sozinha, não cria créditos, revisões ou prêmios.

O [ensaio com o guia da Jornada](audits/2026-12-27/fases-2-8/RETRO-3.md) acompanha o saldo antes e depois da licença do Porto. Para golpes diretos, o servidor verifica o mapeamento de arma e o nome de lança antes da classe do item. Assim, uma lança baseada em espada credita Lanças. A regra de origem do projétil continua separada.

### Curva, poder e transição

Com os valores lineares padrão, o custo do próximo nível é `1.020 + 20 × nível atual`. O total necessário para N é `10 × N² + 1.010 × N`. A inversão usa raiz inteira e preserva a fração no saldo. `level_cap=0` mantém progressão sem teto de jogo, dentro do tipo inteiro da API. Os bônus conservam seus próprios limites. A duração padrão calculada soma 1 s a cada 50 níveis a partir de 2 s, até 22 s. O servidor pode configurar duração fixa.

| XP acumulado | Nível Retro | Resultado |
|---:|---:|---|
| 0 | 0 | Poder inicial zero |
| 1.020 | 1 | Ruptura em Espadas |
| 57.200 | 40 | 800 no nível, faltam 18.300 para Golpes Serrilhados |
| 75.500 | 50 | Golpes Serrilhados |
| 11.010.000 | 1.000 | Os bônus calculados podem saturar |
| 11.031.020 | 1.001 | Mais um ponto de poder |

O poder soma as 17 principais habilitadas. A média inteira de Mineração e Reparo define Fundição. Reparo e Pesca definem Salvamento. As derivadas não somam poder nem gravam XP próprio. Uma fundição de ferro de 25 XP distribui duas parcelas de 12,5 nas origens com os valores de controle. As trilhas Pokémon seguem uma contabilidade separada.

### Ganho e confirmação

O adaptador valida a origem e a proteção. O recibo de combate limita o crédito à vida efetivamente perdida. `experience.direct_pve_xp_multiplier` em `skills.properties` (esquema 7) tem padrão 1 e atua uma vez na base do corpo a corpo PvE elegível, antes dos retornos decrescentes e dos fatores global e individual. Projéteis, PvP, ataques de pets e alvos domesticados ficam fora desse fator. A passagem pelo nível 50 não altera o fator. O motor trunca em quatro casas e aplica o bônus de cabeça elegível. Com a Broca Giga, o multiplicador padrão de 3 incide no XP básico da terra. Cada tesouro sorteado soma seu próprio valor.

Com recuperação habilitada, `PlayerProgressService` aceita o ganho após anexar as pendências ao diário. Uma falha no anexo desfaz a operação. A confirmação SQL e a baixa do diário ocorrem depois. O aviso em jogo indica aceitação pelo serviço. Use o estado da fila e a reconciliação dos eventos para confirmar persistência. A recarga usa outro arquivo e exige gravação antes do efeito.

### Oferta de XP e itens

Para analisar Espadas, use `python3 tools/ritmo-espadas.py --por-perfil tentativas.csv` com [tentativas anônimas](audits/2026-12-27/fases-2-8/README.md#5a-e-5b--ritmo-de-espadas). O marco de desbloqueio escolhido é 50 Retro. Registre busca e deslocamento, tentativas encerradas sem XP e desistências. Compare a mediana do tempo de quem chegou com os quartis de XP por hora de todas as tentativas e a proporção de participantes que chegaram até uma hora. O fator continua em 1× na ausência da amostra.

Super Quebra pode multiplicar as pilhas de uma quebra elegível. O bônus copia os itens do mesmo sorteio, inclusive com Fortuna. A quantidade de pilhas não multiplica o crédito básico. Replantar consome uma unidade em caso de sucesso. A planta nova deve amadurecer antes de voltar a pagar XP. Na montagem com o Porto, verifique a licença de construção também para transformação com sementes, rachadura de tijolos e pesca no gelo.

### Prévia e retorno offline

Com o servidor parado, guarde JARs, configurações, mundo, banco e diários compatíveis. Reconcilie as pendências em uma cópia antes de exportar os saldos. Use TSV UTF-8 com quatro campos por linha, separados por tabulação, sem cabeçalho, na ordem escopo, pseudônimo local, skill, XP decimal com ponto. Linhas com `#` são comentários. Inclua todas as principais com XP de cada perfil. Saldos ausentes são tratados como zero.

```sh
./gradlew --no-daemon :common:classes
cp_java=common/build/classes/java/main:common/build/resources/main:api/build/classes/java/main
java -cp "$cp_java" tools/Retro.java preview copia/skills.properties saldos.tsv > previa.tsv
java -cp "$cp_java" tools/Retro.java cooldowns copia/bigbangskills-cooldowns.dat retorno-v1.dat
```

A prévia informa níveis, poder, limites e XP para recuperar graus. A exportação de recargas cria um arquivo novo para o leitor anterior. Compare contagens e vencimentos antes de substituir qualquer cópia. Mantenha o saldo atual e os eventos recentes ao retornar. Para simular Standard neste JAR, inicie outra JVM com `-Dbigbangskills.scale=STANDARD` e o conjunto de configurações Standard guardado. A opção escolhe curva e catálogo, sem desfazer as demais mudanças de código. O retorno completo exige o conjunto de software anterior.

Revise limites positivos, curvas e tabelas externas antes da troca. Retro exige LINEAR. As tabelas legadas sem marca de escala conservam personalizações e convertem em memória os valores reconhecidos como padrão anterior. Se um valor antigo tiver sido escolhido deliberadamente, declare explicitamente a escala e revise a unidade. Veja [decisão e testes](audits/2026-12-27/fases-2-8/README.md).

---

## Proposta histórica de domínio

O restante deste documento preserva o desenho inicial, incluindo alternativas de persistência, limites e eventos. As regras em homologação estão nas seções acima.

### Regra central

Nenhuma skill escreve diretamente no estado do jogador. Todo ganho vira um `XpRequest` e passa pelo pipeline único:

```text
Minecraft event
  -> adapter normaliza DomainAction
  -> validation
  -> eligibility / protection / anti-exploit
  -> base XP
  -> modifiers
  -> persistence commit
  -> state transition
  -> level/unlock/power events
  -> notification/reward
```

O ganho só é confirmado ao jogador após o commit assíncrono. Isso evita anunciar XP que desaparece se o banco falhar.

## `XpRequest`

```text
requestId: UUID
playerId: UUID
skillId: SkillId
baseAmount: Decimal >= 0
source: XpSource
reason: XpReason
scope: ProgressionScope
context: immutable action snapshot
```

Fontes iniciais:

```text
BLOCK_BREAK, BLOCK_PLACE, ENTITY_KILL, ENTITY_DAMAGE,
FISHING, HARVEST, CRAFT, SMELT, REPAIR, EXPLORATION,
CUSTOM, ADMIN, INTEGRATION
```

Reasons explicam o evento (`natural_ore_break`, `player_kill`, `admin_grant` etc.) e não substituem a fonte.

## Ordem e composição dos modifiers

O resultado é determinístico e auditável:

```text
amount = baseAmount
amount *= skillMultiplier
amount *= globalMultiplier
amount *= serverMultiplier
amount *= worldMultiplier
amount *= permissionMultiplier
amount *= temporaryMultiplier
amount *= eventMultiplier
amount *= partyMultiplier
amount = roundDownToConfiguredPrecision(amount)
amount = clamp(0, perActionCap)
```

Multipliers da mesma camada compõem por produto apenas se a configuração disser isso. No padrão, um multiplier de evento e um multiplier VIP multiplicam; um override administrativo explícito substitui o resultado. Cada modificador possui ID, prioridade, origem e explicação no `XpDecision`.

Exemplo sem valores de balanceamento finais:

```text
100 × 1.00 × 1.10 × 2.00 × 1.20 = 264
```

Não fixar números de XP nesta fase; eles pertencem às definições de gameplay e precisam de testes de curva/balanceamento.

## Curvas

```java
interface XpCurve {
    Decimal xpToNextLevel(int level);
    Decimal totalXpForLevel(int level);
    int levelAt(Decimal totalXp, int maxLevel);
}
```

Implementações previstas:

* `LINEAR`: incremento configurável;
* `EXPONENTIAL`: base e expoente configuráveis;
* `POLYNOMIAL`: parâmetros validados;
* `CUSTOM_TABLE`: tabela finita, com política para além do último item.

As funções devem tratar nível 0, cap, valores exatos no limite, XP fracionário e overflow sem loops por cada ponto de XP. `totalXpForLevel(level)` é a fonte para conversão de comando/admin e migrações.

Perguntas que toda implementação deve responder:

```text
xpToNextLevel(0)
xpToNextLevel(50)
xpToNextLevel(100)
totalXpForLevel(100)
levelAt(totalXpForLevel(100) - epsilon)
levelAt(totalXpForLevel(100))
```

Não haverá uma fórmula “especial” por skill. A definição escolhe a curva e seus parâmetros.

## Transição de nível

1. O estado carregado contém `total_xp`.
2. `levelAt` calcula o novo nível limitado ao cap.
3. O serviço emite um evento por nível atravessado ou um evento agregado com todos os marcos, conforme configuração.
4. Unlocks são resolvidos pela definição e registrados de forma idempotente.
5. Power level é recalculado somente quando uma skill muda.
6. Notifications/rewards recebem eventos internos, nunca o callback do loader.

XP acima do cap não é descartado silenciosamente: o estado mantém total XP somente até a política definida (`cap_total` ou `overflow_buffer`). A primeira versão usará `cap_total` e mostrará “nível máximo”; a decisão pode mudar antes de persistência de produção.

## Power level

```java
interface PowerLevelCalculator {
    int calculate(Collection<SkillState> skills, PowerLevelPolicy policy);
}
```

Políticas previstas:

* soma dos níveis habilitados;
* soma ponderada por categoria;
* média normalizada;
* fórmula customizada registrada.

A primeira política será soma dos níveis habilitados, com testes que excluem skills sem permissão/fora do escopo. Não congelar a fórmula em schema.

## Ações Mining/Woodcutting

`fabric` e `neoforge` traduzem a quebra normal de bloco para uma ação com:

```text
player UUID
block registry ID
world/dimension ID
position snapshot
tool/action metadata
event cancellation/protection result
automation/fake-player flags
```

Mining aceita blocos mineable/pickaxe quando o jogador usa uma picareta, além de reconhecer minérios pela tag `#bigbangskills:mining_ores`; os bonus drops consultam `config/bigbangskills/skills/mining-drops.properties`. Woodcutting consulta `#bigbangskills:woodcutting_logs`; os bonus drops consultam também `config/bigbangskills/skills/woodcutting-drops.properties`. Nenhum dos dois adapters conhece o `SkillState` internamente.

## Abilities e rewards

Abilities passivas são avaliadas dentro do resultado da ação. Ativas seguem:

```text
trigger -> requirements -> permission -> cooldown -> protection check
        -> activate -> duration/timestamp -> expire
```

`CooldownService` mantém `availableAt` por jogador/ability e consulta timestamps; não cria task por jogador. Estado que precisa sobreviver restart entra no schema apenas quando o requisito for explícito; cooldown transitório desaparece no restart.

Rewards escutam `SkillLevelUpEvent`/`AbilityUnlockEvent`, são idempotentes por `(player, unlock, definitionVersion)` e não ficam dentro do parser de skill.

## Eventos internos

```text
SkillXpGainEvent
SkillLevelUpEvent
SkillAbilityUnlockEvent
SkillAbilityActivateEvent
SkillAbilityExpireEvent
PlayerPowerLevelChangeEvent
```

Eventos carregam estado anterior/novo, scope, requestId e origem. Eventos de domínio são internos; uma API pública pode expor cópias estáveis e não canceláveis depois da Fase 1.

## Testes obrigatórios do domínio

* curvas nos níveis 0, 1, 50 e 100;
* total XP e inversão `levelAt`;
* limite e valores exatos;
* composição e arredondamento de modifiers;
* XP rejeitado por mundo, permissão e anti-exploit;
* múltiplos níveis em um único ganho;
* unlock idempotente;
* cooldown antes, no limite e depois do timestamp;
* power level em políticas diferentes;
* serialização dos objetos e requestId repetido.

Não adicionar framework de testes customizado: JUnit/Gradle existente será suficiente quando o projeto for bootstrapado.

## FTB Ultimine

Em servidores Fabric com FTB Ultimine 2101.1.16, `config/bigbangskills/ultimine.properties` controla o XP das quebras adicionais. O padrão é `extra_block_xp=false`. Assim, cada seleção concede XP de quebra para o primeiro bloco elegível e os demais não geram XP de quebra ou de tesouros de habilidades. Alterar para `true` permite crédito por bloco. Reinicie para aplicar. Quebras fora do Ultimine mantêm as regras normais. Efeitos e saques elegíveis permanecem sujeitos às regras e proteções existentes.
