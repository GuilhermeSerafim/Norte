# Piloto local

Compile e rode o launcher conforme o [README](../README.md). Use o simulador para o primeiro ensaio. Nos comandos deste guia, mantenha `$serial` com o identificador do aparelho da bancada.

Para testar ao lado do **Norte** instalado, compile a variante **Norte Piloto** a partir da pasta `android`.

```powershell
.\gradlew.bat -PnortePilot=true "-ProuteApiBase=https://norte-piloto-api.onrender.com" :assembleDebug
```

O APK fica em `build/outputs/apk/debug/Norte-debug.apk`. A opção `nortePilot` define o nome **Norte Piloto** e o pacote `br.com.norte.android.piloto`. Ao distribuir, use o nome `Norte-Piloto-0.7.4.apk` para identificar o arquivo. Nas etapas abaixo, abra e autorize a variante que está testando.

1. Pause o simulador e abra o **Norte**. Se aparecer **Permitir exibição do painel**, toque no botão e habilite a exibição sobre outros apps para o Norte nos ajustes do Android. Volte e toque em **Iniciar leitura**.
2. No diálogo do Android, autorize compartilhar o **Simulador de Ofertas**. Se o sistema só disponibilizar a tela inteira, volte ao simulador. Durante a espera por uma oferta, confira se o painel fica oculto. No compartilhamento de um único app, confira também se o painel some ao sair do simulador e se a leitura volta ao reabri-lo. Para encerrar a leitura, abra o Norte e toque em **Parar leitura** ou encerre o compartilhamento pelo Android.
3. Toque em **Próxima** para ver Ibirapuera e depois Paulista a partir da oferta inicial. Em **Prints** e **Outro print**, confira as imagens sintéticas dos mesmos casos. Observe os avisos de destino e trajeto quando aparecerem. Verifique que **Aceitar** continua acessível no simulador, inclusive se o botão ficar sob o painel.
4. Troque de oferta com um aviso na tela e confirme que o aviso anterior some. Após tocar em **Aceitar**, confira se o painel fica oculto enquanto o simulador busca a próxima oferta. No compartilhamento da tela inteira, mantenha uma oferta estática por alguns segundos e observe se o painel para de alternar entre visível e oculto. Para testar a perda de conexão, encerre o servidor e mostre uma nova oferta. Confira a indicação de dados indisponíveis, reinicie a bancada e faça outra leitura para verificar a recuperação.

Cronometre desde o instante em que cada oferta aparece até o primeiro resumo útil de destino e, separadamente, até o resultado do trajeto. A meta é que o resumo do destino apareça em até sete segundos. Para as ofertas interativas, a tag `NortePilot` associa os marcos **Oferta simulada visível**, **Destino exibido** e **Percurso exibido**. Guarde as medições separadamente por aparelho e registre casos indisponíveis ou acima da meta.

```powershell
adb -s $serial logcat -v time -s NortePilot:I
```

Com a API conectada, o modo `capital` verifica o OCR de uma oferta sintética, a aceitação do destino com embarque fora da capital e o tratamento de uma busca ambígua. O resultado esperado é `INSTRUMENTATION_CODE: -1`.

```powershell
adb -s $serial install -r .\android\build\outputs\apk\androidTest\debug\Norte-debug-androidTest.apk
adb -s $serial shell am instrument -w -e mode capital br.com.norte.android.test/br.com.norte.android.PublicCardCheck
```

Para o ensaio com o **Uber Driver**, aguarde uma oferta com o carro parado, explique o que é compartilhado e peça ao motorista que autorize a captura e selecione o aplicativo no Android. Verifique se os pontos foram confirmados e se o botão original de aceite permanece acessível. Registre tempos e estados sem guardar endereços reais, imagens da tela ou outros dados da oferta. Marque a validação como pendente se faltar a oferta, o aparelho ou o consentimento.
