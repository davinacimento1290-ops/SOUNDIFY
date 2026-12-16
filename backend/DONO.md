# DONO — biblioteca compartilhada do Soundify

O DONO usa o volume persistente Railway montado em `/data`. Os metadados ficam no SQLite (`DATABASE_PATH`) e os arquivos em `DONO_STORAGE_DIR` (padrão `/data/dono`). Isso mantém os arquivos após reinstalação do aplicativo e permite que contas Soundify autenticadas acessem o mesmo catálogo.

## Segurança e primeiro acesso

1. Configure `DONO_SETUP_TOKEN` no Railway com um segredo aleatório de pelo menos 32 caracteres.
2. Faça o primeiro cadastro do proprietário com `POST /dono/setup`, enviando o token no cabeçalho `X-DONO-Setup-Token`.
3. O setup é de uso único. Após criar o proprietário, o endpoint retorna conflito e não permite outro administrador.
4. Use `POST /dono/auth/login` para entrar como proprietário. A senha é armazenada com scrypt e nunca é retornada.
5. Não use a senha provisória antiga `2027`: o primeiro cadastro exige senha de pelo menos 12 caracteres.

## Endpoints

- `POST /dono/setup` — cria o único proprietário; exige `X-DONO-Setup-Token`.
- `POST /dono/auth/login` — login do proprietário.
- `GET /dono/auth/me` — valida a sessão do proprietário.
- `GET /dono/files` — catálogo compartilhado para usuários Soundify autenticados.
- `GET /dono/files/{id}/stream` — reprodução autenticada de MP3/MP4.
- `GET /dono/admin/files` — catálogo administrativo.
- `POST /dono/files` — upload MP3/MP4, somente proprietário.
- `PATCH /dono/files/{id}` — altera o nome exibido, somente proprietário.
- `DELETE /dono/files/{id}` — apaga o arquivo e metadados, somente proprietário.

Uploads são limitados a 60 MiB por arquivo por padrão, verificam extensão, MIME e assinatura básica do contêiner e respeitam o limite total configurável em `DONO_MAX_TOTAL_BYTES` (padrão 450 MiB para deixar margem no volume de 500 MB). IDs e nomes físicos são aleatórios; o nome original não é usado como caminho. Usuários comuns não recebem endpoints de mutação.

## Limites de armazenamento

A implantação atual usa o volume persistente de 500 MB já existente; o limite DONO padrão é 450 MiB. Isso não é armazenamento ilimitado. Para ampliar a biblioteca será necessário aumentar o volume ou migrar os binários para Railway Object Storage (bucket S3), após revisar o plano e custos.

## Testes

Execute `PYTHONPATH=. pytest -q` no diretório `backend`.
