# Painel de skills

![Grade direta e alternativa por categoria, com dados fictícios](menu-skills.png)

A grade direta evita uma etapa para consultar as 19 clássicas. O layout usa o baú de cinco linhas do cliente 1.21.1, com a mesma lógica de consulta do servidor para os dois loaders. A alternativa por categorias exigiria mais uma tela. O desenho compara slots e exemplos de texto, com abreviações no lugar dos itens. A interface real usa itens vanilla e a escala definida pelo cliente.

- Abra `/skills`. Passe o mouse sobre cada item. Só os botões com **» Clique** respondem ao clique esquerdo. A seta volta e a barreira fecha. A tela não ativa habilidades nem movimenta itens.
- O nível e os benefícios refletem o momento em que a ficha abriu. Reabra para atualizar. Chances base pressupõem ação elegível e força máxima. Área, alvo, equipamento, saques secundários e configuração podem mudar o resultado.
- O ranking usa a fonte de `/skills top` e pode ter até 30 segundos de cache. Fundição e Salvamento usam as médias dos pais e não têm ranking por XP próprio.
- No Fabric, o olho abre as quatro trilhas do Cobblemon quando a extensão está disponível. Respeita as condições de consulta do jogador. O painel não emite XP ou chaves.
- `/skills texto` mantém o resumo. Continuam disponíveis `/skills mining`, `/skills top mining`, `/skills ability` com os argumentos e os comandos Pokémon. Administração permanece separada.

## Verificação manual pendente

1. Em ambiente isolado com dois perfis, testar escala automática e a maior escala possível. Conferir as fichas de Adestramento e Corte de Madeira e as bordas dos textos.
2. Conferir nível inicial, progresso parcial, habilidade em uso e limite. Comparar os valores do ranking com o comando. Fechar antes da resposta assíncrona e conferir que o menu não reabre.
3. Verificar clique direito, Shift, arraste, teclas numéricas, descarte e clique duplo. Conferir cursor, inventário e ausência de ações administrativas.
4. Conferir o estado de cada trilha com `/skills pokemon`. A integração de gameplay é independente deste painel.

## Troca coordenada

Antes da janela, conferir que o candidato contém o menu e todas as alterações Pokémon aprovadas. Se o master tiver avançado, reconstruir o JAR integrado com os parâmetros de build público, Cobblemon e Kotlin, repetir os testes e calcular novo SHA-256. Não instalar dois JARs de Skills. Durante a parada autorizada, guardar cópia do JAR e configuração vigentes, conferir o hash e substituir apenas o JAR. Preservar bancos e configurações. Aguardar a partida coordenada e validar versão, log e permissões. Em falha, restaurar o JAR e configuração guardados com o serviço parado.
