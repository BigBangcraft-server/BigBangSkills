# Extensão Pokémon · HML7

Base HML6 `3cf90455155d2571f7ffeeb7a216eb1c68dd7dad`. Esta revisão é um candidato parcial de laboratório para Fabric 1.21.1 e Java 21. A compilação NeoForge verifica o núcleo existente e não inclui o adaptador Pokémon.

> Atualização do candidato pós-HML11. O padrão sem configuração agora é `mode=off`. Para o piloto clássico use `mode=off` também nos arquivos existentes. A descrição de HML7 abaixo é histórica. Captura e Pulso ficam suspensos mesmo com `hunter=true` e `pulso=true`. Apenas um laboratório descartável com pilha mínima, `mode=active`, `hunter=true` e autorização explícita `experimental-capture=true` pode reproduzir a captura. Pulso ainda depende de sua própria opção e de todas as verificações de campo. Uma queda pode preservar o XP e reverter a posse do Pokémon. Não há sincronização de gravação entre o mundo, a equipe, o PC e o SQLite. Não remova recibos antigos nem recrie Pokémon com base na ausência na equipe.

## Usar a montagem de laboratório

Compile com Gradle offline e com dois caminhos absolutos explícitos apontando para os JARs locais de Cobblemon Fabric 1.8.4+1.21.1 e Kotlin stdlib 2.2.20. Esses JARs são apenas dependências de compilação. A montagem sem as duas propriedades omite `Cobblemon184` e conserva o núcleo Fabric.

```sh
./gradlew --offline --no-daemon --max-workers=2 \
  -Pmod_version=0.1.0-hml.7 -Pfabric_loader_version=0.20.1 \
  -Pfabric_api_version=0.116.19+1.21.1 \
  -PcobblemonJar="$cobblemon_jar" -PcobblemonKotlinJar="$kotlin_jar" build
```

Arquivo opcional `config/bigbangskills/pokemon.properties`. Alterações são lidas no próximo boot do laboratório.

```properties
mode=observe
hunter=true
breeder=true
trainer=true
researcher=true
compare-ivs=false
clues=false
```

- `off` não registra os ouvintes. Ausência ou versão incompatível do Cobblemon deixa o ramo Pokémon fora dos comandos. O registro, cálculo de poder, banco e chaves da HML6 continuam separados.
- `observe` reconhece sinais dos quatro eventos e registra contagens no log ao parar. O painel consulta dados, sem conceder XP. `active` aplica apenas a rota candidata de pesquisa em uma montagem mínima reconhecida. Complemento desconhecido ou de atividade bloqueia concessões e comparação de IVs. O filtro usa o mod que fornece as bibliotecas embutidas.
- `/skills pokemon` mostra quatro trilhas e os próximos limiares em PT-BR. `/skills pokemon researcher` pode listar habitats pelas próprias fichas confirmadas. O catálogo de pistas por horário e clima da V2 fica pendente.
- `/skills pokemon breeder comparar 1 2` consulta somente dois espaços de Pokémon próprios na equipe permanente, fora de combate, com `compare-ivs=true` e montagem mínima. Compara seis atributos. Não prevê resultado genético. Não altera os Pokémon.
- Cada ação do Pesquisador exige scanner nativo, visão, alcance, alvo selvagem sem disfarce, Dex confirmada, espécie comum na lista explícita e geração observada a partir de `PlayerSpawner`. A prova é conservada só enquanto a entidade original continua na sessão. Reinício, mudança de entidade, alteração de espécie ou ausência de prova vetam crédito.
- SQLite separado por mundo. Chave original de pesquisa por jogador e UUID de Pokémon. Gravação única com cota e XP na mesma linha. Repetição preserva a decisão e conflito de titular não credita. Limite de fila 256. Não há reconstituição de sinais perdidos no intervalo anterior ao commit. A operação não publica recibos de recompensa para outros mods.
- Para reverter, parar apenas a instância descartável, configurar `mode=off` ou voltar ao JAR base e manter o banco lateral. Os dados clássicos não exigem migração.

## Limites de entrega desta revisão

| Área | Entregue | Bloqueio ou pendência |
|---|---|---|
| Caçador | Observa captura concluída no barramento | XP, Pulso e recuperação dependem de tentativa natural autorizada, liquidação no armazenamento e prova terminal do consumo/ausência de devolução. |
| Criador | Observa eclosão e oferece comparação de IVs próprios | Falta serial do ovo que vincule produção, coleta e consumo. XP, tempo de incubação e alterações genéticas seguem indisponíveis. |
| Treinador | Observa término selvagem sem captura, fuga ou desistência | Falta atribuição manual e escopo comprovado. Acampamento exige revalidação de todos os vetos e sincronização de HP sem contornar ganchos. XP Pokémon exige clamp comprovado com RCT. |
| Pesquisador | Ouve scanner, liga a spawn comum e registra fichas idempotentes no cenário mínimo. Catálogo de habitats confirmado por fichas | Provar percurso natural de scan com dois clientes, cobertura de biomas e comportamento em complementos. Rota de campo e clima ficam pendentes. |
| Essenciais e V3 | Contrato lateral de XP sem publicação externa | Chaves e créditos desta extensão exigem outra aprovação. |

Os testes da aplicação verificam a lógica da camada de progresso. Eles não substituem captura, batalha, eclosão e scan pelo cliente. As provas do laboratório e limitações do candidato ficam no relatório de homologação junto ao JAR.
