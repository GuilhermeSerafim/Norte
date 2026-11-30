# Verificação da interface do Norte

Em 29/11/2026, a equipe verificou o leitor em um emulador Android 15 de 720 × 1280 px e 280 dpi. O teste usou o simulador de ofertas, o seletor de captura do Android e a API local via ADB.

| Cenário | Resultado observado |
| --- | --- |
| Primeira abertura e retorno dos ajustes | **Permitir sobreposição** abriu os ajustes do Android. Após a concessão e o retorno, a tela mostrou **Iniciar leitura**. |
| Notificações e consentimento | Negar a permissão de notificações abriu o seletor. Cancelá-lo mostrou a orientação de nova tentativa. Um novo toque reabriu o seletor. Com a permissão concedida e apenas o canal bloqueado, o atalho abriu os ajustes do canal correto. |
| Marca e acessibilidade | A hierarquia apresentou o nome Norte uma vez. Tab levou o foco a **Iniciar leitura**. Com a fonte a 200%, foi possível rolar até a explicação sobre os dados. A geometria da marca passou na verificação de máscaras e de redução para 24 dp. |
| Painel a 200% | No print da Paulista, o destino apareceu com dois roubos de veículo enquanto a rota estava em cálculo. Depois apareceram as vias com pedidos de reparo. **Detalhes**, rolagem e **Recolher** funcionaram. Ao mudar de print, o conteúdo anterior saiu da tela. |
| Aceite e parada no APK final | A 100% com detalhes abertos e a 200% com o resumo visível, tocar em **Aceitar** levou o simulador a **Buscando próxima oferta…**. **Parar** encerrou o painel. |
| Regressão de altura | Antes da alteração, o painel de detalhes atingia 509 px para um limite de 378 px no cenário compacto. A instrumentação do novo layout passou a 100% e 200%, incluindo rolagem e controles fixos. |

Os 34 testes unitários Android passaram. Os APKs de depuração e instrumentação foram compilados. Os modos de instrumentação de início e painel passaram no APK final. Durante a implementação também passaram as verificações de prints nas duas resoluções, descarte dos pixels, atalho de percurso, notificações permitidas e negadas e consulta da capital.

O ensaio não mediu uma oferta real no POCO nem exercitou Android 8–10 em dispositivo. A verificação de acessibilidade cobriu a hierarquia e o foco por teclado. O emulador não tinha TalkBack instalado para verificar o anúncio por voz.
