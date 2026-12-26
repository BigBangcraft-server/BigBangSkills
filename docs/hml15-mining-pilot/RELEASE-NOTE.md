# Proposta de beta: XP de Mineração

Estado: **beta XP-only autorizado, ativação sujeita ao próximo boot**. Pedro aceitou XP resetável em áreas especiais ainda não cobertas; sem efeitos, drops extras ou recompensas. A situação real de instalação deve ser verificada no registro operacional, não presumida por esta nota. Este perfil preserva os gates clássicos do HML14 e exige uma lista de até quatro UUIDs. O arquivo de exemplo é vazio e, portanto, nega todos os jogadores até a configuração explícita.

Ativa somente XP e níveis de Mineração. As outras 18 skills, habilidades ativas, recompensas de PvP, drops especiais de pesca, Pokémon e chaves ficam desligados. As probabilidades de Double Drops e Mother Lode e os bônus de explosão da Mineração ficam em zero. Desligar habilidades ativas por si só não desliga passivas: os valores de fórmula são parte obrigatória do perfil.

O teste focal `tools/test-mining-profile.sh` carrega cópias dos arquivos de exemplo no código comum real. Verifica XP sem drops extras, cadeia ou custo de habilidade em níveis 0/100/1000, com e sem Toque Suave, e rejeita bloco colocado, origem desconhecida, jogador falso, cancelamento e outra skill desabilitada. Não é teste do Fabric, de rede, das regiões ou de todos os efeitos do jogo.

O pack real foi iniciado em laboratório isolado e o índice Essentials/FTB passou testes de borda e claim 1 → 0 → 1. O gate clássico foi consultado com observador adicional: dentro negado, fora permitido, índice vazio negado. Safari/Gyms/Dungeon usam contratos internos e ainda faltam as negativas com ator real e o efeito da Mineração em suas áreas. Sem prova de um contexto, manter o veto; não usar claims comuns como sinônimo de proteção nem alterar UNKNOWN para CLEAR.

Limitação aceita no beta: o gate não consulta explicitamente a Torre de Batalha nem futuras áreas de BigBangEventos; pode classificá-las como livres e registrar XP resetável. Não interpretar isso como prova de proteção. Permanecem fechados os vetos UNKNOWN existentes, os efeitos e as recompensas. A melhoria posterior é integrar APIs autoritativas dessas áreas ou configurar um perímetro de mundo comum comprovado. Depois conferir hashes, fazer backup se existir, escrever configuração antes do JAR por rename atômico e aguardar restart normal; watchdog de produção pode reiniciar após falha. Não reiniciar manualmente nem apagar dados de outros sistemas.

## Compatibilidade para o próximo boot

O deploy 1.0.14 já colocou Essentials build 1628 e Addons 0.8.17+porto.5 em disco. Os oito bytecodes do pacote de regiões e ModuleManager do Essentials e os 55 bytecodes do pacote de missões do Addons são idênticos aos builds 1625 e porto.3 previamente examinados. As outras mudanças de classe são em loja/economia e voo/telas. O gate aceita expressamente apenas as duas versões adicionais; desconhecidas continuam recusadas. Esta comparação não é homologação de gameplay. A possibilidade de XP resetável em área especial sem integração é aceita para este beta, sem efeitos e sem recompensas.

## Instalação em disco em 25/12/2026

JAR `0.1.0-hml.15-pilot`, SHA-256 `8e9cb519e850dce38829717790acdc235713a7eeaaa73ca4ea0ee70e5eaa0ec5`, compilado a partir do código no commit `f6b5a06`. Configuração instalada antes do JAR e com hashes conferidos; nenhuma instalação anterior do mod foi localizada. O servidor permanecia ativo com o processo anterior, portanto o novo JAR depende do próximo boot. O roster tem uma conta. Nenhum backup anterior do BigBangSkills foi necessário, pois os destinos estavam ausentes. Não foi reiniciado manualmente.

Após o boot: conferir carga, erros de provedor e roster; verificar mineração natural para a conta autorizada fora do spawn, drops vanilla e ausência de efeitos, e uma tentativa no spawn. A proteção de áreas não integradas não está comprovada; o XP produzido nelas é dado de beta resetável. Se houver falha, suspender o piloto e retirar somente o JAR BigBangSkills em uma janela de parada autorizada; preservar configuração, banco do beta e dados dos demais mods para análise. Nunca remover ou restaurar JARs da 1.0.14 como parte desse rollback.
