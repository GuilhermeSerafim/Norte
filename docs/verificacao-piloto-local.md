# Verificação do piloto local

Ensaios em 28/11/2026 no Windows, com emulador Android 15 de 720 × 1280 e POCO de 1220 × 2712. Ambos acessaram a API Norte em loopback por ADB. A busca e o percurso usaram Photon e OSRM.

## Tempos desde a exibição da oferta

| Dispositivo | Oferta | Primeiro aviso de destino | Resultado do percurso | Meta de 7 s para o primeiro aviso |
| --- | --- | ---: | ---: | --- |
| Emulador Android 15 | Ibirapuera, simulador interativo | 3,908 s | 5,612 s | Atingida nesse ensaio |
| Emulador Android 15 | Paulista, simulador interativo | 3,747 s | 5,657 s | Atingida nesse ensaio |
| Emulador Android 15 | Ensaio sem encaminhamento ADB | Consulta indisponível | Percurso indisponível | Sem aviso útil |
| POCO | Simulador, oferta de R$ 27,18 informada pelo motorista | 0,725 s | Indisponível | Atingida para o destino |
| POCO | Simulador, nova tentativa informada pelo motorista | 1,279 s | 5,823 s | Atingida nesse ensaio |
| POCO | Oferta real no Uber Driver | Pendente | Pendente | Pendente |

Os tempos são aproximações de uma passagem por oferta, com a captura em andamento. Foram calculados pela diferença entre os marcos de interface **Oferta simulada visível**, **Destino exibido** e **Percurso exibido** na tag `NortePilot`, sem inspeção quadro a quadro. O botão **Aceitar** apareceu durante os avisos no simulador. Em outro cartão, acioná-lo levou o simulador ao estado **Buscando próxima oferta…**.

## Captura, troca de oferta e rede

- Os prints sintéticos da Paulista e do Ibirapuera foram compartilhados pelo seletor de app do Android e passaram pela captura, OCR, consultas e painel. Paulista exibiu dois roubos de veículo e resultado de percurso. Ibirapuera exibiu três roubos de veículo e resultado de percurso. As duas rotas exibiram a idade da base do SP156. Os tempos dos prints ficaram sem medição.
- Na troca rápida do Morumbi para o Ibirapuera, o comando de troca foi disparado cerca de 45 ms após a exibição do destino do Morumbi, enquanto o percurso ainda estava em cálculo. A notificação anterior foi retirada cerca de 270 ms após o comando. A busca do embarque anterior concluiu depois da retirada, sem um aviso de percurso do Morumbi. O novo painel exibiu o destino e o percurso do Ibirapuera.
- Com o servidor em execução e o encaminhamento ADB removido, uma nova oferta exibiu **Consulta indisponível** e **Percurso indisponível**. Após restaurar o encaminhamento, um novo print da Paulista exibiu novamente o histórico do destino e o resultado do percurso.
- O modo de instrumentação `capital` retornou `INSTRUMENTATION_CODE: -1`. Validou ambiguidade com candidatos injetados, rejeição de ponto fora da malha, OCR da Paulista e consulta ao backend. Com o embarque fora da capital, o destino confirmado manteve o histórico e o percurso ficou indisponível. Os tempos da instrumentação começam após o OCR e ficaram fora da tabela.

## Launcher

- O parser do PowerShell retornou zero erros. Em uma cópia de teste com o APK do simulador ausente, o launcher identificou o caminho correspondente e encerrou com o conjunto de processos Java e o encaminhamento ADB inalterados.
- O launcher iniciou o JVM em loopback, instalou os dois APKs e abriu o simulador. Ctrl+C encerrou o JVM e restaurou uma regra anterior de encaminhamento. Em uma execução sem regra anterior, Ctrl+C encerrou o JVM e removeu a regra criada. O encerramento do JVM durante a execução também restaurou uma regra anterior.
- Com uma sessão ativa no emulador, o launcher recusou novas execuções no mesmo PC antes de consultar o ADB ou iniciar outra JVM. O teste repetiu o serial do emulador e usou um identificador diferente. A primeira sessão restaurou a regra original ao encerrar e a execução seguinte abriu normalmente. Foram exercitados o JDK de `JAVA_HOME` sem Java no PATH e o JDK do PATH com `JAVA_HOME` apontando para um caminho inexistente.
- Em um teste controlado, outro processo ocupou a porta escolhida antes da inicialização. O launcher interrompeu a execução com uma mensagem sobre a porta ocupada, encerrou o processo que havia iniciado e preservou o encaminhamento ADB.

## Pendências no aparelho físico

No POCO, a tentativa das 20h45 confirmou o destino e exibiu **Percurso indisponível** sem consultar o embarque. Na repetição das 20h47, o leitor confirmou o embarque e exibiu o percurso. A tag registra as etapas e os tempos. A identificação da oferta vem do relato do motorista. As duas medições precedem o ajuste na releitura do embarque.

No emulador configurado com as dimensões do POCO, o cartão sintético original da Paulista passou nas duas resoluções. Ao reduzir pela metade só o texto de embarque no cartão de teste, a leitura a 960 px de altura perdeu o embarque e a de 1800 px recuperou os dois endereços. No fluxo completo com o APK ajustado e o cartão original, as duas buscas foram confirmadas. O percurso ficou indisponível em uma tentativa e foi exibido na seguinte.

Após a instalação do APK ajustado no POCO, o leitor exibiu o destino e o percurso em três leituras consecutivas do piloto. Esses registros confirmam a exibição dos resultados. A recuperação do embarque em maior resolução foi verificada separadamente no emulador.

O teste ao vivo depende de uma oferta com o carro parado e do consentimento do motorista. Os tempos, a confirmação dos endereços e a acessibilidade do botão original do Uber Driver continuam pendentes.
