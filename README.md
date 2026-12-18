# Meu Carro OBD2 — ELM327 Bluetooth clássico

Aplicativo Android (Kotlin) para adaptador **ELM327 Bluetooth clássico**
(aquele que pareia com PIN **1234** ou **0000**). Ele conversa com o
adaptador pelo perfil serial do Bluetooth (RFCOMM/SPP), a partir de um
dispositivo **já pareado** no celular.

> Este projeto ainda **não foi testado no carro**. O build é gerado pelo
> GitHub Actions e a leitura real só se confirma com o adaptador plugado,
> a chave ligada e o celular pareado.

## O que o app faz

Interface estilo painel de carro digital (cluster), identidade própria
(preto profundo e azul neon), menu em grade com ícones próprios:

- **Painel** — medidores circulares de velocidade (0–200 km/h) e rotação
  (0–8 mil RPM, faixa vermelha a partir de 6 mil) desenhados em Canvas,
  com arco em gradiente, ponteiro animado, número digital grande e
  varredura inicial dos ponteiros ao abrir o app e ao conectar, como o
  painel do carro ao ligar a chave. Consumo instantâneo estimado e
  autonomia em destaque; temperatura do motor com barra de nível e cor
  por faixa (frio azul, normal verde, atenção a partir de 105 °C,
  crítico a partir de 115 °C, sem diagnosticar causa); combustível,
  carga do motor e acelerador com barras; tensão da bateria e
  temperatura do ar de admissão em cards grandes e legíveis. Status de
  conexão com ponto colorido pulsante quando conectado/conectando.
  Desconectado, os medidores ficam zerados aguardando conexão e os
  demais valores mostram "--": nenhum dado é fingido.
- **Consumo / Tanque** — consumo instantâneo e médio da sessão/viagem em
  km/l (estimativa via MAF; se o carro não informar MAF, mostra
  indisponível), distância e litros estimados da sessão, custo estimado
  da sessão, custo por km, consumo médio do tanque pelos abastecimentos,
  litros restantes estimados e autonomia estimada em km. Cada número diz
  de onde veio a conta; estimativa nunca é apresentada como medição exata.
- **Relatório** — relatório final de desempenho da viagem/sessão, com
  km percorridos, km/l médio e gasto estimado em destaque, além de
  data/hora de início e fim, duração, litros estimados, custo por km,
  velocidade média e máxima, rotação máxima, temperatura máxima do
  motor, tensão mínima/máxima da bateria e nível de combustível
  inicial/final quando o carro informa. Comparação simples com o
  consumo de referência configurado (padrão 14 km/l), incluindo o
  gasto que a mesma distância teria na referência. O relatório é
  gerado pelo botão **RELATÓRIO FINAL DA VIAGEM** (Painel, Consumo/
  Tanque e tela do relatório) ou automaticamente ao desconectar depois
  de rodar; sem viagem registrada, a tela diz isso sem inventar número.
  Os últimos 50 relatórios ficam salvos no aparelho, podem ser abertos
  pelo histórico, excluídos com confirmação e compartilhados/copiados
  como texto (WhatsApp etc.). Litros, km/l e gasto são estimativas via
  MAF para gasolina, com o preço do litro usado na conta exibido; sem
  MAF, ficam indisponíveis.
- **Falhas / Diagnóstico — motor e elétrica (v1.5)** — botão
  **VERIFICAR FALHAS** (na seção e atalho no Painel) roda a varredura
  completa em um toque, com progresso na tela, usando a conexão do
  serviço em segundo plano sem derrubar a leitura nem a viagem:
  códigos confirmados (03), pendentes (07) e permanentes (0A, quando o
  carro/ELM responde; se não responder, o app diz que não foi possível
  ler), luz da injeção (MIL) e monitores de prontidão (0101),
  temperatura, rotação, carga, acelerador, MAF/MAP, ajustes de
  combustível curto/longo prazo (0106/0107) e avanço de ignição (010E)
  quando o carro informa, cada item com leitura simples
  (normal/atenção/crítico) e faixa declarada. A parte elétrica mostra a
  tensão da bateria/alternador (ATRV ou 0142) interpretada por estado —
  motor desligado (referência 12,4–12,8 V) e motor ligado/carregando
  (referência 13,5–14,8 V) — com teste orientado em duas etapas e as
  duas medições registradas no aparelho. Os códigos são agrupados por
  sistema (Motor, Elétrica e sensores, Emissões, Transmissão,
  Rede/comunicação, Outros) com severidade simples e explicação em
  português do dicionário offline; código desconhecido continua sem
  significado inventado. Resumo no topo com data/hora e botões
  compartilhar/copiar o diagnóstico em texto. É leitura indicativa, não
  diagnóstico fechado nem teste completo de bateria/alternador.
  Leitura individual de confirmadas/pendentes continua disponível e
  apagar falhas (modo 04) só com confirmação dupla e aviso de que
  apagar não conserta o defeito.
- **Abastecimentos** — histórico salvo no aparelho, aceita vírgula ou
  ponto, marcação de tanque cheio, exclusão de registro e consumo médio
  tanque cheio a tanque cheio quando há dados suficientes.
- **Velocidade precisa (v1.5)** — no carro do Franklim o app marcava
  2 km/h a mais, então a **correção da velocidade** padrão é
  **-2 km/h**, editável em Configurações (aceita vírgula, faixa de
  -15 a +15). A velocidade exibida é a do carro mais a correção, nunca
  negativa (parado continua 0), e vale de forma consistente para o
  velocímetro, a distância da viagem, a velocidade média/máxima do
  relatório, o km/l instantâneo e a velocidade na notificação. O
  Painel mostra a conta de forma discreta (ex.: carro 62 → exibido
  60 km/h). Trocar a correção com a viagem em andamento vale dali em
  diante, sem reescrever o que já foi contado; ajuste se trocar de
  carro ou de pneu.
- **Configurações / Ajuda** — preço da gasolina, consumo de referência,
  capacidade do tanque e correção da velocidade editáveis, instruções
  de conexão, ajuda de segundo plano/bateria e log técnico.
- **Segundo plano sem desconectar (v1.4)** — conectado, a conexão, o
  loop de leitura e a contagem da viagem vivem num serviço em primeiro
  plano (foreground service), não na tela: minimizar o app, trocar de
  app, apagar a tela ou fechar a tela **não desconecta nem zera** km,
  km/l e gasto. Uma notificação permanente mostra km percorridos,
  km/l médio e gasto estimado, com ação **Desconectar** (encerra de
  verdade e gera o relatório final se houver viagem válida); tocar na
  notificação reabre o app já com os valores atuais da viagem. Se o
  socket cair (adaptador fora de alcance, carro desligado), o app tenta
  reconectar sozinho no mesmo adaptador até 5 vezes com espera
  crescente, sem zerar a viagem; se não voltar, salva o relatório final
  e avisa na notificação. Desconexão manual nunca reconecta. A sessão é
  gravada no aparelho: se o Android matar o processo mesmo assim, ao
  reabrir o app a conexão é retomada com a contagem restaurada.
  Desconectado, o serviço para e a notificação some.
- **"--" explicado** — a tela Consumo/Tanque diz por que algo está
  "--": desconectado, carro sem MAF (km/l indisponível), carro parado
  (mostra o consumo da marcha lenta em l/h), sem nível de combustível
  ou sem capacidade do tanque configurada. Autonomia usa litros
  manuais quando informados, dizendo a fonte.

### Valores padrão (editáveis)

- Gasolina: **R$ 6,34/litro** e consumo de referência **14 km/l** —
  valores informados pelo Franklim, usados como referência de conta.
  Não são preço atual garantido; ajuste em Configurações quando mudar.
- Capacidade do tanque: começa **sem valor**, para preencher com a do
  carro. Sem ela (ou sem nível de combustível do carro), os litros
  restantes podem ser informados manualmente na tela Consumo/Tanque.
- Correção da velocidade: **-2 km/h**, da medição do Franklim no carro
  dele (o app marcava 2 km/h a mais). Editável em Configurações.

## Como gerar o APK pelo GitHub Actions

Este repositório **não tem gradle wrapper** (o `gradlew` antigo era um
script falso e foi removido). O workflow instala o Gradle 8.5, compatível
com o Android Gradle Plugin 8.2.2 e o JDK 17 do projeto.

1. Envie todos os arquivos deste projeto para o repositório
   `franklimcarvalho/meu-carro-obd2-` (branch `main`).
2. No GitHub, abra a aba **Actions**. O workflow **Build APK** roda
   sozinho a cada push; também dá para rodar manualmente em
   **Build APK > Run workflow**.
3. Quando terminar verde, abra a execução e baixe o artefato
   **app-debug-apk** (contém `app-debug.apk`). O artefato fica disponível
   por 30 dias.
4. Se ficar vermelho, abra o passo que falhou e copie o erro: é ele que
   diz o que corrigir. Não presuma que compilou sem ver o passo verde.

Para compilar no computador (opcional): JDK 17 + Gradle 8.5 instalados,
depois `gradle assembleDebug`. O APK sai em
`app/build/outputs/apk/debug/app-debug.apk`.

## Como instalar no celular

1. Passe o `app-debug.apk` para o celular e toque nele.
2. O Android vai pedir permissão para instalar de **fontes desconhecidas**
   (instalar aplicativos desconhecidos) para o app que abriu o arquivo
   (Arquivos, navegador etc.). Permita só para essa instalação.
3. É um APK de depuração (debug), sem assinatura de loja: serve para uso
   próprio e teste, não para publicar na Play Store.

## Como parear e usar

1. Plugue o ELM327 na porta OBD2 do carro e ligue a chave (ou o motor).
2. No celular: **Configurações > Bluetooth**, toque no adaptador
   (geralmente **OBDII** ou **ELM327**) e informe o PIN **1234** ou **0000**.
3. Abra o app e toque em **CONECTAR OBD2**. Se houver mais de um
   adaptador pareado, o app mostra a lista para escolher.
4. Feche outros apps de OBD2 (Torque, Car Scanner etc.): só um app por
   vez consegue falar com o adaptador.
5. No Android 12 ou superior, o app pede a permissão de Bluetooth na
   primeira conexão; sem ela, não consegue falar com o adaptador.
6. No Android 13 ou superior, o app pede a permissão de **notificação**
   ao conectar: ela é para a notificação permanente do segundo plano.
   Negar não trava a conexão, mas o Android pode matar o serviço em
   segundo plano e desconectar — o ideal é permitir.
7. Se o celular for agressivo na economia de bateria e mesmo assim
   desconectar em segundo plano, libere o app em **Configurações >
   Aplicativos > Meu Carro OBD2 > Bateria > Sem restrições** (ou
   "permitir atividade em segundo plano"; o nome varia por marca). A
   tela Configurações do app tem botão que abre esse caminho.

## Limites honestos

- **Não testado ainda no carro do Franklim.** Clones de ELM327 variam;
  se a conexão falhar, o log técnico em Configurações/Ajuda mostra onde
  parou (socket, ATZ, protocolo ou central sem resposta).
- Nem todo carro informa **nível de combustível (PID 012F)** nem **massa
  de ar/MAF (PID 0110)**. Sem MAF, consumo instantâneo e da sessão ficam
  indisponíveis — o app não inventa número. Sem nível, use os litros
  restantes manuais para a autonomia.
- Consumo por MAF é **estimativa calculada para gasolina**
  (ar/combustível 14,7:1). Em carro flex rodando com etanol, o número
  real muda.
- Autonomia é estimativa (litros restantes x consumo médio). Não confie
  até a última gota.
- No relatório final, km percorridos e velocidades vêm da leitura do
  carro; litros, km/l e gasto são estimativas via MAF (gasolina), não
  medição do tanque. Sem MAF ou sem nível de combustível, esses campos
  aparecem como indisponíveis.
- O dicionário de falhas cobre os códigos mais comuns; código específico
  do fabricante pode não estar cadastrado e é mostrado como tal.
- Apagar código de falha **não conserta o defeito** e zera os dados de
  prontidão da central.

## Segurança

- Não opere o app dirigindo.
- Temperatura do motor em atenção (≥ 105 °C) ou crítica (≥ 115 °C):
  pare com segurança e procure um mecânico. O app não diagnostica a causa.
- Anote ou fotografe os códigos de falha antes de apagar.

## Estrutura do projeto

```
app/src/main/java/com/meucarro/obd2/
  MainActivity.kt     tela, menu, painel, consumo, falhas, abastecimento
  ObdService.kt       segundo plano: conexão, leitura, viagem, notificação
  GaugeView.kt        medidor circular do cluster (Canvas, animado)
  LevelBarView.kt     barra de nível animada dos indicadores
  Elm327Client.kt     socket SPP, leitura até o prompt ">", timeouts, erros
  ObdParser.kt        conversão de PIDs e decodificação de DTC
  DtcDictionary.kt    dicionário offline de códigos em português
  FuelStore.kt        histórico de abastecimentos e conta de consumo
  TripReportStore.kt  relatórios finais de viagem e contas de desempenho
  ConfigStore.kt      preço, referência, tanque e litros manuais
app/src/main/res/     layout, tema preto/azul neon e ícone vetorial
.github/workflows/    build do APK no GitHub Actions (Gradle 8.5)
tests/conferencia.py  conferência estática do projeto (sem Android SDK)
docs/CHECKLIST.md     o que foi conferido e o que só o build/carro confirma
```

Versão do app: 1.4 (versionCode 5). Android mínimo: 7.0 (API 24).
