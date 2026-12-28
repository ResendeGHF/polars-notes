# Sincronização, segurança, backups e atualizações

Esta página documenta recursos de rede opcionais, fronteiras de armazenamento/criptografia, backups, atualizações e segurança operacional. Os arquivos `PRIVACY.md` e `SECURITY.md` do repositório são as políticas autoritativas; este wiki os resume para usuários técnicos.

## Arquitetura de sincronização em nuvem

O Polars suporta cinco provedores de nuvem opcionais mais troca manual. A sincronização em nuvem atua na pasta de notas que você concedeu; o Polars não opera relay nem nuvem Polars.

- **Planejador compartilhado:** todos os provedores usam o mesmo `Syncer`/`Planner` de três vias estilo Git contra registros de último acordo por caminho (`SyncStore`), visões de hash de conteúdo/tamanho/mtime, um painel de fila/retentativa de sincronização, selos no explorador, prompts de conflito/exclusão e a lista de ignorados estilo Gitignore `.xnote/syncignore`. Conflitos nunca sobrescrevem silenciosamente: escolha manter o meu/deles/ambos (outra cópia sufixada pelo dispositivo), resolva exclusão vs edição, etc.
- **Regras de ignorados:** `.xnote/syncignore` suporta âncoras `/`, `*`, `**`, `?`, classes de caracteres, negação `!`, `/` final para pastas; menus **Não sincronizar** gravam/removem entradas. A Lixeira é local e não sincronizada; modelos/modelos de notas e sidecars seguem regras de caminho (arquivos de metadados/cor/fixado de sidecar podem mesclar entrada por entrada).
- **Cofres formato 2:** o marcador `.xnotes-vault` e entradas opacas `xf.*`/`xd.*` sincronizam sem chaves, mesmo enquanto bloqueados. Tokens de sufixo de conflito preservam nomes base criptografados; exclusões removem entradas criptografadas diretamente em vez de gravar nomes em texto puro nos metadados da Lixeira. Cofres formato 1 legados mantêm nomes em texto puro + conteúdo criptografado.
- **Estado/credenciais:** tokens/registros do Drive ficam em `noBackupFilesDir/sync/`; outros provedores armazenam credenciais em prefs `SecureBlob` criptografadas pelo AndroidKeyStore e registros/logs em `noBackupFilesDir/sync-<provider>/`. Desconectar limpa apenas credenciais/estado locais daquele provedor; arquivos remotos permanecem até serem excluídos no serviço. Mudar a pasta concedida ou encontrar uma árvore ilegível/vazia pausa em vez de excluir dados remotos. A presença de `.stfolder` do Syncthing dispara um aviso de conflito.

### Google Drive

- Conecte em **Sincronização** ou Configurações → Sincronização; OAuth 2.0 Authorization Code no navegador do sistema com **PKCE S256**, `state` aleatório de 24 bytes, listener de loopback único em `127.0.0.1` (credenciais de cliente de app Desktop fornecidas em tempo de build via `drive-credentials.properties` não rastreado; ausente/vazio desativa o Drive).
- Escopo: **`https://www.googleapis.com/auth/drive.file`** apenas. O Polars vê/modifica arquivos que cria/abre sob uma pasta **`Polars`** no Drive do usuário (pasta legada `xnotes` adotada/renomeada uma vez para manter registros de sincronização válidos). Nenhum SDK do Google é embutido; chamadas usam HTTPS da plataforma.
- Espelha notas, PDFs, sidecars, anexos compatíveis e pequenas miniaturas de capa (usadas para listar notas somente na nuvem antes do download); suporta feed de mudanças incremental/tokens de página, download ao abrir ou automático, verificações automáticas/periódicas/manuais (1/3/5/15/30 min ou manual), somente Wi-Fi, push/pull/fetch, tratamento opaco de cofre criptografado.
- Arquivos comuns do Drive **não** são adicionalmente criptografados ponta a ponta pelo Polars; use cofres formato 2 ou OpenPGP para confidencialidade no cliente. Desconectar revoga o token de atualização, limpa estado/capas locais e deixa os arquivos no Drive.

### Nextcloud, Filen, Dropbox e WebDAV

Selecione um provedor em Sincronização/Configurações → Serviço de sincronização; cada um faz login separadamente e mantém suas próprias credenciais/registros.

| Provedor | Configuração / autenticação | Local de armazenamento | Observações |
| --- | --- | --- | --- |
| Nextcloud | URL do servidor, nome de usuário, senha de app (crie em Nextcloud → Configurações → Segurança → Dispositivos e sessões); Basic HTTP sobre HTTPS | `Polars` na raiz da conta | Padrão **Aceitar somente https**; HTTP simples exige confirmação explícita e expõe credenciais/notas. Credenciais em `nextcloud_secure.xml` (`SecureBlob` AES-256-GCM via chave AndroidKeyStore). |
| WebDAV | URL completa da pasta como raiz de sincronização, nome de usuário, senha; Basic sobre HTTPS | URL da pasta fornecida | Mesmo padrão somente HTTPS/aviso explícito de HTTP e `SecureBlob` (`webdav_secure.xml`); o operador controla o armazenamento. |
| Filen | Email/senha + 2FA opcional; derivação de chave no cliente (PBKDF2-SHA512 para auth legado v2, Argon2id para auth v3 via Bouncy Castle) | `Polars` sob a pasta base da conta | Criptografia AES-256-GCM no cliente do Filen para nomes/metadados/blocos; chave de API/chaves mestras/sessão em `filen_secure.xml`; o servidor vê cargas criptografadas + metadados da conta. |
| Dropbox | OAuth 2.0 PKCE S256 no navegador com chave pública do app; cole o código de curta duração de volta, troque por token de atualização + email da conta | `Polars` na raiz da conta | Sem SDK do Dropbox; token de atualização/email em `dropbox_secure.xml`; HTTPS da plataforma. |

Provedores sem feeds de mudança do Drive relistam pastas e identificam versões por ETag do Nextcloud, `rev` do Dropbox, UUID do Filen, além de hashes de conteúdo/comparação byte a byte; não enviam miniaturas de capa nem mantêm histórico remoto de revisões, então a comparação de conflito baixa a cópia remota atual. Arquivos comuns no Nextcloud/WebDAV/Dropbox não são adicionalmente criptografados ponta a ponta pelo Polars; o Filen fornece sua própria criptografia no cliente. Todos os provedores movem texto cifrado/entradas opacas do cofre sem alteração.

## Sincronização ao vivo com companheiro desktop (Linux)

- Conexão LAN direta dispositivo-a-dispositivo (ou USB `adb reverse tcp:42317 tcp:42317` com `127.0.0.1`); sem relay de nuvem.
- **Identidade:** cada lado gera certificados X.509 autoassinados RSA-2048 (SHA-256 com RSA, validade ~10 anos, SANs de localhost) em PKCS12 na memória; impressões digitais SHA-256 mostradas como hex com dois-pontos.
- **Transporte:** somente TLS mútuo (TLS 1.3/1.2 quando suportado); nenhum socket em texto puro. Confiança no primeiro uso + código de pareamento aleatório de 6 dígitos; impressão digital do certificado do companheiro fixada persistentemente (`companion_pins.json` + armazenamento Room de dispositivos). Substituir um certificado exige esquecer/parear novamente; pins desconhecidos/obsoletos são recusados.
- **Enquadramento/atividade:** quadros JSON sobre TLS mútuo com números de sequência por conexão, batimentos de 20 s, timeout de silêncio de 60 s, backoff exponencial (2/5/15/30 s).
- **Autorização/concessões:** companheiro pareado vê apenas arquivos/pastas explicitamente concedidos (concessões de pasta cobrem subárvore; UI de pasta parcial tri-estado). Caminhos não compartilhados são omitidos e rejeitados; pedidos de criação/exclusão exigem aprovação do usuário. Vários companheiros lembrados, um ativo, renomear/editar/trocar/esquecer; esquecer remove pin/endereço/concessões.
- **Sincronização de documento ao vivo:** motor autoritativo pelo host troca operações em quadros para traços confirmados e ao vivo, estilos de página, caixas de texto, tabelas, imagens, áudio, marcações, adicionar/remover página, edições de sala, estado da viewport, criação de arquivo, links de arquivo, exclusões; amostras de traço ao vivo transmitem durante o desenho enquanto versões confirmadas/jornais de operações se atualizam após desconexão. Versões base obsoletas recebem `resync`; gravações são validadas via temp+rename; flags de inversão somente locais são removidas dos bytes servidos. Arquivos de cofre criptografado permanecem texto cifrado opaco + marcador.
- **Núcleo legado dormente de snapshot HTTP:** `ShareServer` também contém uma superfície `/api/*` somente TLS com autenticação bearer/ETag/range/lease por arquivo (limite de PUT 128 MiB, mDNS `_xnoteshare._tcp`, atrasos em falha de autenticação); não exposta pela UI atual. Notas de protocolo em `docs/share-sync.md`.

## Cast na rede local

- Ative **Cast** antes de usar: menu **+** da barra de abas ou **Configurações → Barra de ferramentas → Barras de seleção e abas**; depois pressione **Iniciar** no popover do Cast (mostra endereço LAN e contagem de espectadores; escolha **Página** ou **Tela**).
- Inicia um servidor HTTP/MJPEG simples no dispositivo vinculado ao endereço LAN do telefone, porta 8000 ou próxima porta livre, somente enquanto o Cast estiver ativo; para quando desativado ou o editor se aposenta. Sem mDNS/diretório; compartilhe a URL exibida.
- **Página** serve a página renderizada atual; **Tela** serve a área da tela ao vivo fora do chrome. Traços ao vivo são capturados e compostos durante o desenho para notas paginadas e telas infinitas (captura de tela infinita pinta ambas as camadas GL antes do chrome da janela). A captura pula quadros ociosos, sobrepõe a codificação JPEG em segundo plano, envia buffers reutilizáveis a 1280 px de borda longa com qualidade JPEG adaptativa, reutiliza renderização de página estática em cache, usa escritor de socket com buffer/TCP sem delay.
- **Segurança:** HTTP simples sem autenticação na LAN. Qualquer pessoa naquela rede com a URL pode assistir; use só em redes confiáveis, escolha Página/Tela conscientemente e pressione Parar ao terminar. Quadros ficam só na memória; `tray.json` guarda apenas o modo Página/Tela. Pastas criptografadas são descriptografadas na tela enquanto abertas — evite transmitir conteúdo sensível.

## Pastas criptografadas (cofres)

- Crie no explorador/Início `+` → **Nova pasta criptografada**. Versões atuais criam **formato 2**; **formato 1** legado continua legível.
- **Hierarquia de senha/chave:** Argon2id (Bouncy Castle 1.3) com sal aleatório de 16 bytes; padrão 64 MiB de memória/3 iterações/1 lane; limites aceitos no cabeçalho 8.192–262.144 KiB, 1–16 iterações, 1–4 lanes (valores fora dos limites rejeitados antes do alongamento). KEK derivada da senha envolve uma chave de dados aleatória de 256 bits com AES-256-GCM; magic do cabeçalho `XNV1`, versão, custo KDF, sal, nonce, chave envolvida, AAD vinculada à versão (`xnotes-vault-header-v1`/`v2`). Apenas a chave de dados permanece na memória do `VaultSession` enquanto desbloqueado; bloquear zera-a.
- **Conteúdo dos arquivos:** AES-256-GCM nonce aleatório de 96 bits + tag de 128 bits, AAD `xnotes-vault-file-v1`, magic do envelope `XNE1`; arquivos legados sem envelope passam na importação e são selados no próximo salvamento; falhas de autenticação rejeitam antes de liberar texto puro.
- **Nomes de arquivo formato 2:** AES-256-GCM-SIV determinístico (RFC 8452) sob chave por diretório derivada por HMAC-SHA256(chave de dados, dirId estável de 128 bits). Arquivos `xf.<base32 nonce>.<base32 ciphertext>`; pastas `xd.<hex dirId>.<base32 nonce>.<base32 ciphertext>`; dirId autenticado como AAD para nomes de filhos permanecerem vinculados quando movidos/renomeados; sufixos de conflito carregados em tokens extras `.s<base32>` decodificados para sufixos visíveis `(Device)`/numerados. Base32/hex minúsculo para SAF/sincronização insensíveis a maiúsculas.
- **Visão virtual/texto puro:** notas desbloqueadas usam arquivos de trabalho privados em `filesDir/vaultwork/`, sobrescritos com zeros e excluídos ao bloquear/fechar (`secureDelete`/`secureDeleteTree`). Notas de cofre são excluídas de índices de links/RAG, recentes, fixados, metadados da Lixeira, estado de visualização em disco; cofres formato 2 não podem ser aninhados. Exclusões removem entradas criptografadas diretamente.
- **Vazamento de metadados:** nome da pasta raiz do cofre, marcador `.xnotes-vault`, forma da árvore, contagem de entradas, tamanhos, timestamps e igualdade determinística de nomes inalterados permanecem observáveis para armazenamento/sincronização. Formato 1 também expõe nomes originais em texto puro. Sem recuperação de senha; perder a senha perde os dados permanentemente. A zeragem é por melhor esforço em runtimes/flash gerenciados.

## Notas OpenPGP

- **Configurações → Segurança** gerencia chaves localmente via Bouncy Castle; sem keyserver/busca automática.
- Chaves: assinatura Ed25519 + criptografia Curve25519/X25519; chaves secretas blindadas armazenadas em `filesDir/pgp/`, criptografadas com AES-256 e contagem S2K iterada `0x96` (~720k iterações SHA-256) sob a frase secreta da chave. A UI exige ≥8 caracteres para novas chaves; chaves importadas podem não ter frase secreta.
- Exportar: a nota escolhida é assinada (SHA-512) + criptografada (AES-256 com detecção de integridade/modificação) para uma chave pública destinatária, nome de arquivo literal preservado; original inalterado. Importar (**Importar nota criptografada** no Início `+`) exige chave de verificação confiável/importada, verifica integridade+assinatura antes de retornar texto puro; mensagens adulteradas/incompatíveis retornam erros genéricos. Buffers descriptografados zerados por melhor esforço. Chaves/arquivos só saem do dispositivo via seletor/compartilhamento/sincronização que você invocar.

## Privacidade e design local-first

- Sem contas Polars, anúncios, analytics, telemetria própria ou relay/servidor Polars. Notas ficam no dispositivo a menos que você invoque recursos de rede opcionais (atualizações, sincronização, companheiro, Cast, LLM, downloads de modelos/pacotes) ou exporte/compartilhe.
- **Destinos de rede:** GitHub Releases (atualizações e modelos `Sponka-Math-Models` fixados de matemática manuscrita: TexTeller 3.0 padrão, pix2text-mfr 1.5, PP-FormulaNet-L 1.0), OAuth/API do Google Drive, Nextcloud/WebDAV, Filen, Dropbox, PyPI/CDN (pacotes Python permitidos), endpoint do provedor LLM (incluindo um endpoint personalizado de LLM para matemática manuscrita), serviços de modelo/diagnósticos do SDK do ML Kit, companheiro LAN pareado, navegadores Cast na LAN. Veja README/PRIVACY para dados por destino.
- **Ressalvas de SDKs de terceiros embutidos:** o ONNX Runtime 1.30.0 inclui um inicializador/cliente de telemetria (`ai.onnxruntime.telemetry.*`) inicializado na partida do processo; o Polars não o desativa. O ML Kit Digital Ink traz componentes Google ML Kit/Firebase/transporte de dados que podem enviar diagnósticos/pedidos de modelo; o SDK Onyx BOOX é fechado e adiciona permissões de manifesto/comportamento desconhecido possivelmente (Polars invoca apenas seu auxiliar de caneta em hardware BOOX). Eles são divulgados em `PRIVACY.md`/`SECURITY.md`; um build endurecido removendo/desativando-os é escolha de build.
- **Dados privados do app:** configurações/config, caches, arquivos de trabalho de sessão/aba, miniaturas, arquivos temporários de PDF/imagem, modelos baixados, cópias de trabalho do motor Python/pacotes/sandbox (`python_notes/`), índices SQLite locais (`llm_rag.db`, `note_links.db`, `note_keywords.db`), logs/estado de sincronização, trabalho de cofre, chaves, DB/certificados do companheiro. A maioria é excluída do backup; veja abaixo.
- **Chaves de API de LLM:** `latex_ai.xml` privado para perfis nomeados; chave personalizada de matemática manuscrita em `math_llm_secure.xml` criptografada com AndroidKeyStore AES-256-GCM (`SecureBlob`); nenhuma entra em backups de configurações ou backup Android. Definições de perfis LLM, URL/modelo/prompt personalizados de matemática e políticas de ferramentas VLM são preferências comuns em `config/` sem chaves e podem entrar em backups de configurações/Android. Endpoints `http://` de LLM personalizado fora da rede local não são criptografados e mostram aviso; selecionar API de LLM personalizada envia PNGs renderizados da caligrafia e prompts ao endpoint configurado.
- **Código Python e ferramentas VLM:** execução local no processo sob sandbox Android + guarda de caminhos Python (não uma prisão do SO); barreira Permitir/Perguntar/Negar por ferramenta (padrão Perguntar) mostra argumentos e código Python antes da execução; Negar retorna recusa. Resultados aprovados de ferramentas/saídas Python podem ser enviados ao provedor LLM configurado. Pacotes de runtime vêm somente do catálogo PyPI permitido com hosts somente HTTPS, `py3-none-any`, SHA-256 e verificações de arquivo. Veja [Python Notebook](python-notebook.md) e [Chat LLM e ferramentas VLM do Math Studio](llm-and-vlm-tools.md).

## Backup Android e backups de configurações

### Android Auto Backup / transferência de dispositivo

`backup_rules.xml` e `data_extraction_rules.xml` usam uma lista explícita de permissões somente de:

- `filesDir/config` (configurações portáteis do app/metadados de UI, definições de perfis sem chaves, metadados de recentes/fixados/visualização de pasta)
- `fonts/`, `templates/`, `stamps/`, `theme/` importados
- prefs de posicionamento de painel `zoombar.xml`, `pencilcase.xml`

Todo o resto é excluído por omissão, incluindo notas do armazenamento interno integrado (`getExternalFilesDir(null)/Notes`), `vaultwork/`, `pgp/`, `share/`, `note_thumbs/`, `session*/`, `tab-sessions/`, `pdfsrc*`, `noteimg*`, `savetmp*`, `batchpdf*`, `port*`, `pdfexport/`, `pdfcommit/`, `recordings/`, `addons/`, `python_notes/`, `llm_rag.db`, `note_links.db`, `note_keywords.db`, `noBackupFilesDir/sync*/`, prefs de credenciais de nuvem, `latex_ai.xml`, `math_llm_secure.xml`, `companion.xml`, `note_tabs_workspace.xml`. Modelos de matemática baixados ficam em `addons/math-ocr/models/<id>/` e são excluídos pela omissão de `addons/`. Desative backup/transferência de dispositivo Android nas configurações do sistema para impedir que até configurações/ativos permitidos saiam.

### Backup ZIP portátil de configurações

- Configurações → Dispositivo → **Exportar configurações / Importar configurações**.
- Contém `settings.json` (toda preferência do app) + fontes/modelos/adesivos/tema de código/ativos de aparência importados.
- Estado vinculado ao dispositivo fica de fora na exportação e é mantido na importação: URI da pasta de notas, fixados, recentes, visualizações por pasta, flags de janela/sessão, flags de onboarding/notificação, estado local.
- **Nunca incluídos:** notas/PDFs/áudio, pastas criptografadas/dados do cofre, chaves de API/chaves de perfil LLM, tokens/senhas Drive/Nextcloud/Filen/Dropbox/WebDAV, chaves privadas PGP, segredos de pareamento/TLS do companheiro, pacotes/sandboxes Python instalados.
- A importação valida caminhos de entrada, mescla preferências, aplica ao vivo (incluindo cadência de sincronização, abas, configuração de página, tema) e atualiza o `SyncEngine`. Tema de código importado permanece até ser redefinido.

## Atualizações automáticas e releases

- **Verificar GitHub Releases** (`api.github.com/repos/ResendeGHF/polars-notes/releases/latest`) ao abrir quando **Atualizações automáticas** está habilitado (padrão ligado), ou **Verificar atualizações** manual em Sobre. No máximo uma vez por processo.
- Compara `versionName` numérico pontuado; quando igual, analisa o `versionCode` de build anunciado (`Version code: <N>` no corpo do release ou `(<N>)` no final do título/release do GitHub) e oferece atualização somente se for estritamente maior que o `packageManager.versionCode` instalado.
- Baixa o primeiro ativo `.apk` por HTTPS (cadeias de redirecionamento permitidas, limite 300 MiB) para `cache/updates/` com nome de arquivo incluindo o versionCode anunciado; verifica nome do pacote e versionCode anunciado antes de oferecer instalação via `FileProvider` + instalador de pacotes Android. Se precisar de "instalar apps desconhecidos", abre Configurações e retoma a instalação pendente.
- APKs oficiais são somente do GitHub Releases e assinados com a chave de release; o Android impõe continuidade de assinatura em atualizações. Para verificação mais forte, compare `apksigner verify --print-certs`/impressão digital SHA-256 do `keytool` com `SECURITY.md`. Detalhes do fluxo de release, regras de atualização somente por versionCode, regras de chave de assinatura e segredos do repositório estão em `SECURITY.md`.
- Auxiliares locais: `python3 scripts/bump_version.py --help` atualiza versionName/versionCode/linha de versão do README; `python3 scripts/release.py --help` valida changelog/versão e envia tags ou atualização somente de versionCode.

## Ajuda e redefinições

- **Sobre → Tutorial interativo** inicia o tour guiado expandido em arquivos temporários de prática (descartados ao finalizar; preferências restauradas).
- **Sobre → Wiki** abre esta documentação; links de ação abrem Configurações, guia de configuração ou tutorial.
- **Sobre → Licenças de código aberto** lista bibliotecas embutidas, créditos da comunidade, avisos e textos completos de licença agrupados por app/comunidade/bibliotecas/fontes/nativas/dados/plataforma; lidos localmente.
- **Sobre → Tutorial e configuração** pode repetir o guia de configuração; as mudanças de configuração alteram apenas ajustes.
- **Configurações → Dispositivo** tem redefinição por página e **Redefinir tudo** (apenas preferências; notas/arquivos permanecem).
- **Sobre** leva ao repositório GitHub para bugs/pedidos de recursos; reporte vulnerabilidades em privado via GitHub Security Advisories como descrito em `SECURITY.md` (nunca inclua senhas de cofre/chaves de API/notas pessoais).
