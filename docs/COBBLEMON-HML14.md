# HML14 · política de campo Pokémon em revisão

Candidato isolado para revisão. **Não instalar no pack compartilhado.** A base é `478a2ce`.

O Pesquisador pode reutilizar o gate clássico somente quando o provedor foi inicializado e o ID e a versão exata constam da matriz. A autorização verifica o jogador e sua posição naquele momento. A ação de scan continua verificando também o Pokémon, a origem natural, a sessão, a visão e o gate do alvo. Uma recusa ou falha do gate bloqueia a ação.

Qualquer complemento sem cobertura permanece `UNKNOWN` e impede o modo de campo. Filhos de provedores de atividade não são automaticamente considerados seguros. O modo de Pesquisa certificado é separado do ambiente mínimo. Fora do mínimo, captura, Pulso, Treinador, pistas, comparação, rota e acampamento permanecem bloqueados. Em perfil restrito, `trainer-credit=true` é rejeitado até a homologação das negativas.

O patch de Treinador conserva a referência original do alvo e renova o gate ao término. A prova independente de HML12 confirmou a vitória positiva. Ainda falta comprovar alvo movido a área protegida, troca de dimensão, remoção antecipada e estado desconhecido. A referência retida pode continuar existindo após a entidade ser removida. Não habilitar por esse teste positivo.

O pack de produção não está coberto integralmente. Em uma comparação somente de hashes e nomes, o laboratório tinha 80 de 101 JARs idênticos, um mesmo nome com bytes diferentes e 20 ausentes. A cópia remota em lote foi rejeitada pela revisão automática por risco de transferência de código privado. O laboratório local registra pelo menos 88 IDs fora da cobertura de Pesquisa, incluindo BigBangCobbleEvents, BigBangEventos, Cobblemon Battle Tower e LegendaryMonuments. A política não reconhece esses IDs apenas por versão ou por estarem em um arquivo de pack. O gate atual recusa seus contextos.

O BigBangCobbleEvents 0.1.0 efetivamente cria ocorrências e possui estado de serviço e diário internos. A versão no código-fonte de trabalho possui organização diferente da instalada. Uma ponte deve ser verificada contra o JAR exato e seu ciclo de vida. BigBangEventos apresenta uma API pública de sessões, mas o perímetro e visitantes ainda precisam de contrato. A torre e demais complementos também requerem avaliação. Definir contratos autoritativos por versão, inclusive falha e saída, antes de marcar como conhecidos.

O boot mínimo de HML13 e os boots de HML14 com e sem um mod sintético desconhecido passaram em servidor Fabric descartável, com loopback isolado, sob o lock de Minecraft e sem cliente. Em HML14, o desconhecido manteve `activeContext=false`. Nenhuma ação de scan ou batalha foi executada nesses boots. O E2E anterior mostrou scan e crédito em HML12, não nesta revisão. Repetir o scan real, a sétima marca, os limites e o controle negativo no JAR HML14.

A cópia do conjunto exato deve ser autorizada de forma específica ou fornecida por um pacote de laboratório já aprovado. Depois validar os hashes, montagem limpa e dependências, executar sequencialmente sob o lock e testar spawn, quatro provedores, raias e saída, mais as negativas de Treinador. Não alterar o produtor de créditos ou converter `UNKNOWN` em `CLEAR` pela simples presença de versão no pack. Sem essa prova, não publicar ou instalar.
