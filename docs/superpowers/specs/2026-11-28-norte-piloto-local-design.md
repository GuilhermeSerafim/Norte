# Norte · piloto Android local

## Objetivo

Validar no POCO, com o carro parado, se uma oferta real do Uber Driver gera um primeiro aviso útil em até **7 segundos desde que a oferta aparece**. O primeiro aviso traz o histórico de roubo e furto de veículos a até 1 km do destino. O mesmo aviso recebe os pedidos de tapa-buraco do percurso estimado quando a consulta termina. O motorista mantém o botão de aceite do Uber Driver.

## Abordagens

- **Escolha para o piloto local.** Android nativo em Java, Gradle e ML Kit, com backend Java 21 e Spring Boot no PC acessado via ADB. Reaproveita o leitor 0.7.2 e o código que já resolve endereços e analisa o percurso. O Norte nasce em uma pasta independente, com histórico próprio.
- **Piloto pelo 4G:** a mesma stack com backend em HTTPS. Resolve o uso longe do PC e amplia o trabalho de operação. Pode ser adotado após a validação local.
- **Reescrita do leitor ou da API:** implicaria revalidar captura, OCR, geocodificação e cálculo do percurso. O piloto aproveita as implementações que já foram exercitadas.

## Interface do motorista

Na tela inicial, o botão **Iniciar leitura** abre o seletor de captura do Android. O motorista autoriza a sessão e seleciona o Uber Driver quando o sistema oferece a escolha de um app. Se o Android oferecer apenas o compartilhamento da tela inteira, o motorista volta ao Uber Driver para o teste. O Norte mostra um painel compacto sem cobrir o botão **Aceitar** do Uber Driver.

```text
2 roubos de veículo · até 1 km do destino
Pediram conserto na Av. Nove de Julho

Detalhes                         Parar
```

O texto acima é um exemplo. A primeira linha aparece quando o destino é confirmado. A segunda passa de **Calculando rota…** para o resultado do percurso estimado ou **Percurso indisponível**. **Detalhes** mostra a fonte, o período dos registros e as ruas encontradas. **Parar** encerra a captura e retira o aviso.

## Fluxo e limites

- Cobertura inicial restrita ao município de São Paulo. Validar endereços pelo Photon e pelo limite municipal do IBGE. Consultar o Photon a cada oferta distinta, sem cache de resultados de endereço no leitor ou na API para o piloto.
- Calcular o histórico com os registros da capital dentro do raio de 1 km. O histórico pode ser exibido com o desembarque confirmado na capital e o embarque fora dela. O aviso de percurso exige os dois pontos confirmados na capital. Se parte da rota ficar fora do município, indicar a cobertura parcial nos detalhes.
- OCR e histórico da SSP no aparelho. O backend recebe os termos de busca e as coordenadas necessárias para a rota. Descartar as capturas após o OCR e manter endereços e imagens fora dos logs.
- Um aviso por oferta. Exibir o destino assim que confirmado, atualizar com o percurso e retirar ao trocar ou sumir a oferta. Com endereço ambíguo, sem cobertura ou sem conexão, mostrar o estado correspondente, sem inferir risco baixo. Com embarque ilegível, o destino confirmado ainda pode aparecer.
- Usar os snapshots de SSP, SP156 e IBGE já integrados. Identificar fonte e período nos detalhes. Usar Photon e OSRM para endereços e rota estimada. O SP156 representa pedidos de serviço registrados na data da base.
- O APK do motorista oferece leitura automática e o controle de encerrar a sessão. O simulador fica em módulo separado. O piloto se limita ao Uber Driver e à segurança do destino e do trajeto. Fogo Cruzado, OTT360, notícias, cálculo financeiro e contas ficam para outra etapa.

## Aceite

Gerar os APKs do leitor e do simulador e o JAR do backend. Compartilhar a tela do simulador no POCO para verificar captura, OCR, consulta e painel com os prints da Paulista e do Ibirapuera. Verificar também destino ambíguo, indisponibilidade do servidor e troca rápida de oferta. Registrar separadamente o resultado simulado e o de uma oferta real do Uber Driver, incluindo o intervalo até o primeiro aviso útil. A observação ao vivo depende de uma oferta e da autorização de captura no aparelho.

A execução gera commits locais no Norte. A publicação é uma decisão separada. Após a validação local, a próxima entrega pode usar a mesma stack com uma API em HTTPS, um APK assinado e um beta pelo 4G.
