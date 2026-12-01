# Dados e atribuição

| Fonte | Recorte aplicado no piloto |
| --- | --- |
| SSP-SP | Veículos subtraídos no município de São Paulo, de janeiro a setembro de 2026. O leitor consulta o histórico no aparelho em um raio de 1 km do destino confirmado. [Veículos Subtraídos 2026](https://www.ssp.sp.gov.br/assets/estatistica/transparencia/baseDados/veiculosSub/VeiculosSubtraidos_2026.xlsx) |
| SP156 | Pedidos de tapa-buraco de julho a setembro de 2026, com status na publicação de 13 de outubro de 2026. Para o aviso, a API considera pedidos abertos na data da base, na mesma via e até 300 m do percurso estimado. [Terceiro trimestre de 2026](https://dados.prefeitura.sp.gov.br/dataset/dados-do-sp156/resource/f67fcc12-8da4-485f-92a3-d2af40cc771e) |
| IBGE | Malha do município de São Paulo, código **3550308**, usada para validar os pontos e a cobertura do percurso. [Malha municipal](https://servicodados.ibge.gov.br/api/v3/malhas/municipios/3550308?formato=application%2Fvnd.geo%2Bjson&qualidade=maxima) |
| GeoSampa | Perímetros em nível de lote dos shopping centers e malha dos distritos administrativos da capital, obtidos em 30/11/2026. Dados da Prefeitura do Município de São Paulo, SMUL/Geoinfo, com listagem de shoppings da Abrasce. A camada de shoppings foi revisada em 29/05/2026, na escala 1:5.000. Licença CC BY-SA 4.0. [Metadados Shopping Center](https://metadados.geosampa.prefeitura.sp.gov.br/geonetwork/srv/api/records/247ecb5a-c6ba-4fa4-9eeb-9c1429776b05) · [Licença de uso do GeoSampa](https://prefeitura.sp.gov.br/web/licenciamento/w/licen%C3%A7a-para-uso-de-dados-do-geosampa) |
| OpenStreetMap | © colaboradores do OpenStreetMap. O Photon consulta endereços e o OSRM calcula o percurso estimado. [Atribuição e licença](https://www.openstreetmap.org/copyright) · [Photon](https://github.com/komoot/photon) · [OSRM](https://project-osrm.org/) |

A contagem da SSP depende dos registros com localização disponível no recorte e descreve fatos históricos. Zero registros significa que a base não encontrou ocorrências elegíveis naquele raio. O SP156 registra solicitações de serviço, que podem se repetir. Consulte **Detalhes** para ver a data da base e eventuais trechos fora da cobertura.

O reconhecimento de tela e a contagem de ocorrências rodam no Android. A captura é descartada após a leitura. A busca encaminha o nome do local ou o endereço ao backend e ao Photon. A consulta do percurso encaminha as coordenadas ao backend e ao OSRM.

## Atualização do catálogo de shoppings

O asset `android/src/main/assets/official-malls.json` guarda o nome normalizado e os polígonos de cada shopping, com anéis exteriores e internos em longitude e latitude WGS84. Atribui um distrito quando sua geometria válida cobre o shopping inteiro e nenhum outro distrito sobrepõe o interior. Um shopping dentro da extensão de uma geometria distrital inválida fica sem distrito. O perímetro documenta a área do estabelecimento. A identificação de uma entrada depende de uma fonte que publique esse ponto.

Baixe as exportações completas em GeoJSON EPSG:4326 e execute a importação em um ambiente Python separado. O APK usa o asset versionado e o Gradle executa sem Shapely. [Shopping Center WFS](https://wfs.geosampa.prefeitura.sp.gov.br/geoserver/geoportal/wfs?service=WFS&version=2.0.0&request=GetFeature&typeNames=geoportal%3Aequipamento_shopping_center&outputFormat=application%2Fjson&srsName=EPSG%3A4326&count=200) · [Distrito Municipal WFS](https://wfs.geosampa.prefeitura.sp.gov.br/geoserver/geoportal/wfs?service=WFS&version=2.0.0&request=GetFeature&typeNames=geoportal%3Adistrito_municipal&outputFormat=application%2Fjson&srsName=EPSG%3A4326&count=200)

```text
python -m pip install shapely==2.1.2
python scripts/import_official_malls.py equipamento_shopping_center.geojson distrito_municipal.geojson --retrieved-on 2026-11-30 --output android/src/main/assets/official-malls.json
python -m unittest discover -s scripts -p test_import_official_malls.py
```

Use a data do download em `--retrieved-on` ao atualizar a base. Preserve a atribuição à Prefeitura de São Paulo, à SMUL/Geoinfo e à Abrasce ao redistribuir o catálogo ou seus derivados sob CC BY-SA 4.0.

## Simulador

O simulador desenha os cartões de oferta de teste sobre um fundo de mapa fictício gerado com ImageGen.
