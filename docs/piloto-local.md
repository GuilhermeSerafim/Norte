# Piloto local

Compile e rode o launcher conforme o [README](../README.md). Use o simulador para o primeiro ensaio. Nos comandos deste guia, mantenha `$serial` com o identificador do aparelho da bancada.

1. Pause o simulador. Abra o **Norte** e habilite **Permitir exibição sobre outros apps** para o próprio Norte nos ajustes do Android. Volte e toque em **Iniciar leitura**. No Android 13 ou superior, autorize as notificações para testar também o aviso do sistema.
2. No diálogo do Android, autorize compartilhar o **Simulador de Ofertas**. Se o sistema só disponibilizar a tela inteira, volte ao simulador. A sessão dura cinco minutos e **Parar** encerra a leitura e retira o aviso.
3. Toque em **Próxima** para ver Ibirapuera e depois Paulista a partir da oferta inicial. Em **Prints** e **Outro print**, confira as imagens sintéticas dos mesmos casos. Observe o resumo de destino, o estado do percurso e **Detalhes**. Verifique que **Aceitar** continua acessível no simulador.
4. Troque novamente de oferta enquanto o percurso estiver calculando. Confira se o painel e a notificação antigos saem e se uma resposta atrasada deixa de atualizá-los. Para testar a perda de conexão, encerre o servidor e mostre uma nova oferta. Confira **Consulta indisponível** e **Percurso indisponível**. Reinicie a bancada e faça uma nova leitura para verificar a recuperação.

Cronometre desde o instante em que cada oferta aparece até o primeiro aviso útil de destino e, separadamente, até o resultado do percurso. A meta é que o primeiro aviso útil apareça em até sete segundos. Para as ofertas interativas, a tag `NortePilot` associa os marcos **Oferta simulada visível**, **Destino exibido** e **Percurso exibido**. Guarde as medições separadamente por aparelho e registre casos indisponíveis ou acima da meta.

```powershell
adb -s $serial logcat -v time -s NortePilot:I
```

Com a API conectada, o modo `capital` verifica o OCR de uma oferta sintética, a aceitação do destino com embarque fora da capital e o tratamento de uma busca ambígua. O resultado esperado é `INSTRUMENTATION_CODE: -1`.

```powershell
adb -s $serial install -r .\android\build\outputs\apk\androidTest\debug\Norte-debug-androidTest.apk
adb -s $serial shell am instrument -w -e mode capital br.com.norte.android.test/br.com.norte.android.PublicCardCheck
```

Para o ensaio com o **Uber Driver**, aguarde uma oferta com o carro parado, explique o que é compartilhado e peça ao motorista que autorize a captura e selecione o aplicativo no Android. Verifique se os pontos foram confirmados e se o botão original de aceite permanece acessível. Registre tempos e estados sem guardar endereços reais, imagens da tela ou outros dados da oferta. Marque a validação como pendente se faltar a oferta, o aparelho ou o consentimento.
