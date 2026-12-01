# Norte · interface do motorista e identidade visual

## Intenção

O motorista prepara uma sessão de cinco minutos com o carro parado. Ao receber uma oferta, precisa distinguir rapidamente o histórico do destino dos pedidos de tapa-buraco no trajeto. O objetivo do piloto continua sendo observar o primeiro aviso útil em até sete segundos. A tela inicial atende quem está preparando a primeira leitura e quem volta com as permissões concedidas.

## Abordagens

O brainstorming considerou uma configuração guiada em etapas e uma tela única sensível às permissões. A primeira oferece mais espaço para explicar cada autorização, mas exige conciliar a navegação do app com as idas aos ajustes do Android. A escolha proposta é a tela única. Ao voltar dos ajustes, o motorista encontra no mesmo lugar a próxima ação disponível.

## Tela inicial

Ordem visual e de leitura, de cima para baixo:

    [símbolo N] Norte
    Leitura de ofertas
    São Paulo · Sessões de 5 minutos
    [estado da permissão e instrução curta]
    [Permitir sobreposição ou Iniciar leitura]
    [ajuste de notificações, quando aplicável]
    Como seus dados são usados
    [explicação da captura, endereços e coordenadas]

A permissão de sobreposição determina a ação principal. Ao retornar dos ajustes, consultar novamente a permissão. Preservar a solicitação de notificações nas versões aplicáveis, o início da captura após a resposta e o atalho de reparo do canal quando pertinente. Manter a explicação visível na página antes do consentimento: OCR no aparelho, envio do nome do local ou rua e número ao servidor e ao Photon e envio das coordenadas ao roteador. A tela rola com fontes ampliadas.

Durante o preparo, mostrar progresso, explicar que o seletor do Android abrirá e impedir acionamento duplicado. Cancelar o compartilhamento devolve a ação disponível. Ao concedê-lo, orientar a abrir o app selecionado. O estado da tela descreve a permissão ou o resultado do seletor. O serviço controla a duração e o encerramento da captura.

## Aviso sobre a oferta

Conservar o painel de 235 dp no canto superior direito, limitado à largura disponível, com superfície escura opaca. Em espera, apresentar o estado do leitor e **Parar**. Na oferta, mostrar primeiro o resumo do destino e depois o do caminho, cada qual com o pictograma existente. O destino confirmado aparece mesmo enquanto o percurso está em cálculo. Usar os textos e estados dos apresentadores existentes, inclusive endereço incerto, falha, ausência de registros e alerta da plataforma. A cor âmbar reforça uma ocorrência descrita no texto. Não atribuir notas de segurança.

**Detalhes** troca os resumos por duas seções, “Até 1 km do destino” e “No caminho estimado”, com os dados, fontes e períodos já disponíveis. **Recolher** retorna ao resumo. Limitar o painel inteiro à metade superior da área útil em retrato. Reservar espaço aos controles e tornar só o conteúdo rolável quando faltar altura, inclusive no resumo. Manter os comandos acessíveis com fonte ampliada. Preservar as flags da janela, a suspensão visual durante reconfirmação do OCR, a limpeza ao mudar de oferta, a atualização da notificação e o encerramento por **Parar**. Não adicionar imagens ou animações ao caminho entre reconhecimento e aviso.

## Identidade e biblioteca

Criar um símbolo original de uma cor. A diagonal do N liga duas hastes, e a haste direita termina em ponta voltada para o norte. Usar o símbolo junto ao nome **Norte** na abertura e isolado no ícone adaptativo do launcher. Prever a variante monocromática para ícones temáticos do Android. Testar a silhueta sob máscaras circular e quadrada arredondada e a 24 dp. O nome acessível da marca deve ser anunciado uma única vez.

Escolhas propostas pela equipe: Material Components for Android Views 1.12.0 na tela inicial, aproveitando o Java e o Gradle existentes. Manter Views leves no serviço e compartilhar recursos de cor, forma e tipografia. Usar a fonte do sistema, superfície clara marfim, texto verde-tinta escuro e botão principal verde-tinta com texto claro. No painel, texto marfim em fundo escuro. Espaçamento da tela em múltiplos de 4 dp, texto escalável em sp, contraste mínimo de 4,5:1 no texto e áreas de toque de pelo menos 48 dp. A implementação escolhe os valores finais das cores e as proporções do símbolo dentro desses critérios.

## Escopo e verificação

A entrega inclui interface Android do leitor, logo vetorial reutilizável e ícones do launcher. API, simulador, modelos de dados, notificações funcionais, OCR, prazo da sessão e contrato de privacidade continuam regidos pelo piloto. Não há mapa novo, conta, histórico de sessões ou ação de aceitar corrida.

- Compilar com a plataforma 35 e manter Android 8 como mínimo. Rodar os testes unitários e verificações existentes que exercitam os fluxos alterados.
- Verificar primeira abertura, retorno com permissão concedida, notificações negadas e cancelamento do compartilhamento. Conferir rótulos, foco e anúncio da ação principal com acessibilidade.
- Usar a oferta do simulador para verificar espera, destino antes da rota, detalhe longo, recolhimento, troca de oferta e parada. Repetir em retrato compacto com fonte normal e a 200%. O botão Aceitar do simulador permanece desobstruído e Parar permanece alcançável.
- Registrar quais cenários foram observados em dispositivo ou emulador. A medição em oferta real no POCO depende do consentimento de captura e da disponibilidade de uma oferta.
