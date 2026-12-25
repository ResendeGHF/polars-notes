# Sincronização, segurança, backups e atualizações

## Sincronização Google Drive

- Opcional e desligada por padrão; conecte em **Sincronização → Conectar Google Drive**.
- O Polars usa o escopo **`drive.file`**: enxerga apenas arquivos que cria e guarda notas diretamente no seu Drive pessoal, sem relay do Polars.
- Opções: baixar notas novas ao abrir ou automaticamente; intervalo de verificação; apenas Wi‑Fi (Configurações → Sincronização).
- Se a nota mudar em dois dispositivos, o Polars pergunta qual versão manter em vez de sobrescrever. Status, alterações recentes, uso de espaço e ações necessárias aparecem na página Sincronização.
- Desconectar mantém as notas no dispositivo e não apaga nada do Drive.
- Notas em pasta criptografada ficam fora de índices locais de RAG/links; arquivos do cofre sincronizam como arquivos criptografados opacos.

## Companheiro desktop

- Compartilha notas pela rede local com TLS mútuo.
- Ative em Sincronização; pareie com o código de 6 dígitos mostrado pelo companheiro; escolha quais arquivos ele pode ver.
- Compartilhamento/gravação somente LAN opcionais, sem conta.

## Pastas criptografadas (cofres)

- Crie pelo explorador; conteúdo e nomes de arquivos/pastas são criptografados em disco e na sincronização.
- A senha não pode ser recuperada se esquecida. Bloquear apaga arquivos temporários em texto puro; desbloqueie para abrir/criar notas dentro.
- Nomes de cofres são ofuscados e cofres sincronizam como arquivos opacos.

## Notas OpenPGP

- **Configurações → Segurança** gerencia chaves OpenPGP.
- Exporte uma nota como cópia **assinada e criptografada**; importe notas criptografadas com **Importar nota criptografada** no menu de arquivo. A nota original não muda.

## Privacidade e design local-first

- Sem contas Polars, anúncios, analytics ou telemetria.
- Notas ficam no dispositivo a menos que você ative sincronização/companheiro ou exporte.
- Backup do Android e backup de configurações incluem apenas ajustes e ativos de aparência permitidos; notas, pastas criptografadas e segredos/credenciais não entram. Índices locais em texto puro, como o grafo de links e o índice normalizado de palavras-chave/nomes, também ficam fora; o grafo é reconstruído a partir dos arquivos das notas ao abri-las e ao atualizar o Grafo, e a busca por palavras-chave é reconstruída a partir dos sidecars de metadados das pastas quando necessário.
- Chaves de API ficam em cofre privado e nunca entram nos backups.

## Backups de configurações

- Exporte/importe em Configurações → Sobre/backups ou controles **Backup de configurações**.
- Zip portátil contém `settings.json` e fontes importadas, modelos, adesivos, temas de código e ativos de aparência permitidos; todas as preferências do app entram.
- Estado local do dispositivo fica fora na exportação e é mantido na importação: pasta de notas, fixados, recentes, visualizações por pasta, estado de janela/sessão, onboarding, flags de notificação.
- **Não incluídos:** dados de notas, pastas criptografadas, chaves de API/perfis de LLM, tokens do Drive, chaves privadas PGP, segredos de pareamento do companheiro.
- A importação aplica preferências restauradas ao vivo (incluindo cadência de sincronização, abas, página, tema) e reconfigura o `SyncEngine`.

## Atualizações automáticas e releases

- Verifica **GitHub Releases** ao abrir quando **Atualizações automáticas** está ativo; botão **Verificar atualizações** em Sobre.
- Compara o `versionName` do release; se os nomes coincidirem, compara o `versionCode` anunciado (`Version code: <N>` no corpo ou `(<N>)` no título) com o `versionCode` instalado, permitindo atualizações só de código sem nova versão/tag.
- Baixa o primeiro `.apk` por HTTPS (limite 300 MiB) para `cache/updates/` com nome que inclui o build anunciado; verifica pacote e `versionCode` antes de oferecer instalação.
- Instalação via instalador Android; se precisar de “instalar apps desconhecidos”, abre Configurações e retoma.
- Releases apenas em GitHub Releases, assinados; verificações automáticas rodam no máximo uma vez por processo.

## Ajuda e redefinições

- **Sobre → Wiki** abre esta documentação; **Sobre → Tutorial interativo** inicia o tour guiado em arquivos temporários de prática.
- **Configurações → Dispositivo** tem **Redefinir tudo**; redefinições de página restauram só aquela categoria.
- Links do Wiki (`polars://setup`) reexecutam o guia de configuração; ele altera só ajustes, nunca notas.
- **Sobre → Licenças de código aberto** lista bibliotecas e textos de licença.
- **Sobre** leva ao repositório GitHub para bugs e pedidos de recurso.
- Use a busca no topo de Configurações para achar ajustes por nome ou descrição.
