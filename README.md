# Norte

Piloto Android para consultar o histórico de roubo e furto de veículos perto do destino de uma oferta e os pedidos de tapa-buraco no percurso estimado, dentro do município de São Paulo.

## Compilar no Windows

Use JDK 21, Maven 3.9, Python 3 no PATH e Android SDK com a plataforma 35 e Platform Tools. Disponibilize o JDK em `JAVA_HOME` ou no PATH e configure `ANDROID_HOME` para o SDK. O projeto inclui o Gradle Wrapper. O primeiro build precisa de internet para baixar dependências. O leitor e o simulador exigem Android 8 ou superior.

Execute os comandos abaixo na raiz do repositório.

```powershell
mvn -f .\api\pom.xml clean package
Push-Location .\android
.\gradlew.bat assembleDebug assembleDebugAndroidTest
Pop-Location
```

O launcher usa o JAR `api/target/norte-api-0.1.0.jar` e os APKs `android/build/outputs/apk/debug/Norte-debug.apk` e `android/simulador/build/outputs/apk/debug/simulador-debug.apk`. O APK de instrumentação é necessário apenas para as verificações descritas no guia.

## Rodar o piloto

Ative a depuração USB ou sem fio no Android, conecte e desbloqueie o aparelho e aceite a autorização de depuração. Com um único aparelho conectado e autorizado, execute o comando abaixo na raiz do repositório. O PC precisa ter acesso à internet para o Photon e o OSRM.

```powershell
.\scripts\Testar-Norte.ps1
```

Se houver mais de uma conexão autorizada, o script lista os identificadores disponíveis. Execute novamente com `-Serial` seguido do identificador desejado.

O launcher abre o simulador e disponibiliza a API em uma porta local do PC, acessível pelo encaminhamento ADB da porta 8080 do dispositivo. Rode uma sessão do Norte por vez no PC. Mantenha a sessão ADB e o PowerShell abertos. Ao terminar, pressione Ctrl+C com o dispositivo conectado.

Siga o [guia do piloto](docs/piloto-local.md) para autorizar a captura e testar os avisos. Consulte as [fontes e os limites dos dados](docs/dados.md).

## Integração contínua

O GitHub Actions executa a CI em pull requests e a cada push na `main`. A API sobe em uma porta de teste, recebe uma busca de endereço por HTTP e usa as coordenadas encontradas para consultar os reparos no percurso. O teste usa respostas locais de Photon e OSRM e cruza a rota com a base SP156 do projeto. Para reproduzir no PC, execute `mvn -f api/pom.xml verify`.

O job Android roda os testes unitários, compila o leitor e o simulador e executa o ML Kit em um emulador Android 15. Ele verifica os endereços de três ofertas em duas resoluções, o descarte dos pixels e o comportamento do leitor quando um endereço fica sem confirmação. [Execuções da CI](https://github.com/GuilhermeSerafim/norte/actions/workflows/ci.yml)
