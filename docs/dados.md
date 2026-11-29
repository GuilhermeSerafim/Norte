# Dados e atribuição

| Fonte | Recorte aplicado no piloto |
| --- | --- |
| SSP-SP | Veículos subtraídos no município de São Paulo, de janeiro a setembro de 2026. O leitor consulta o histórico no aparelho em um raio de 1 km do destino confirmado. [Veículos Subtraídos 2026](https://www.ssp.sp.gov.br/assets/estatistica/transparencia/baseDados/veiculosSub/VeiculosSubtraidos_2026.xlsx) |
| SP156 | Pedidos de tapa-buraco de julho a setembro de 2026, com status na publicação de 13 de outubro de 2026. Para o aviso, a API considera pedidos abertos na data da base, na mesma via e até 300 m do percurso estimado. [Terceiro trimestre de 2026](https://dados.prefeitura.sp.gov.br/dataset/dados-do-sp156/resource/f67fcc12-8da4-485f-92a3-d2af40cc771e) |
| IBGE | Malha do município de São Paulo, código **3550308**, usada para validar os pontos e a cobertura do percurso. [Malha municipal](https://servicodados.ibge.gov.br/api/v3/malhas/municipios/3550308?formato=application%2Fvnd.geo%2Bjson&qualidade=maxima) |
| OpenStreetMap | © colaboradores do OpenStreetMap. O Photon consulta endereços e o OSRM calcula o percurso estimado. [Atribuição e licença](https://www.openstreetmap.org/copyright) · [Photon](https://github.com/komoot/photon) · [OSRM](https://project-osrm.org/) |

A contagem da SSP depende dos registros com localização disponível no recorte e descreve fatos históricos. Zero registros significa que a base não encontrou ocorrências elegíveis naquele raio. O SP156 registra solicitações de serviço, que podem se repetir. Consulte **Detalhes** para ver a data da base e eventuais trechos fora da cobertura.

O reconhecimento de tela e a contagem de ocorrências rodam no Android. A captura é descartada após a leitura. A busca encaminha o nome do local ou o endereço ao backend e ao Photon. A consulta do percurso encaminha as coordenadas ao backend e ao OSRM.

O simulador desenha os cartões de oferta de teste sobre um fundo de mapa fictício gerado com ImageGen.
