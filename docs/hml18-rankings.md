# HML18 público para o pacote de rankings

Usar um único JAR de Skills. Manter a configuração Pokémon do HML17, os arquivos clássicos e o backup existente. O HML17 continua disponível para a janela sem rankings. A troca requer backend parado e coordenação com o responsável pela janela.

O inventário do boot de 26/12 às 06h31 correspondeu aos 239 IDs externos do catálogo HML17. Com Essentials 1629 e os quatro JARs abaixo, são 240 externos, 241 com Skills. Na comparação das classes dos dois JARs remapeados, HML17 acusou quatro divergências e dois provedores incompatíveis. HML18 não acusou divergências. O perfil original continua aceito. Uma troca parcial do quarteto bloqueia Pokémon. Falhas nos provedores continuam vetando a ação.

A verificação dos JARs confirmou os campos e métodos consultados por ClassicGate e ProductionActivity em Safari e Dungeon, inclusive protectedBlock, admissions, observers, inRun, inMenu, protectedArea, restrict e isInExpedition. A versão selecionada de org_xerial_sqlite-jdbc deve continuar em 3.46.1.0. O SQLite 3.46.0.0 incluído nos candidatos usa o mesmo ID.

Aprovados 32 testes Fabric, 4 de cartões e 59 verificações estáticas. O ensaio de catálogo usa metadados reais e simula a seleção do próximo boot. Falta confirmação no servidor após a janela, incluindo activeContext=true e vetos em Safari e Dungeon. Não misturar builds intermediários.

## SHA-256 dos artefatos conferidos

```text
09cd0e664c3c9c52ab52e2efcf4c49355def8f1e2d75875284b36f87e7146625  fabric/build/libs/bigbangskills-fabric-0.1.0-hml.18-public.jar
44e477f051b29da317af1450e98d35bc7bce458875002e2384fc1cd5cb1bef31  docs/hml17-pokemon/pokemon.properties
083e31d4e3edff5f1e897db548108a11e860ca4fb161c6341f9dc526d6989148  mods/bigbangdungeon-1.7.5.jar
d0ab60ec4713c59edb8c847ddd33c36dbab2775a9de10a659ae81f3932344f67  mods/bigbangfishing-0.3.6.jar
b00c2526bcc182a1dcd6c54352cf1c81055c18211083fae94e4254c4a8f659c8  mods/bigbangleaderboards-0.1.0.jar
9236b74d9b0cea3eaf03975906f79ea2accbe787d6695a39183be4a08af87e6e  mods/bigbangsafari-0.1.4.jar
```
