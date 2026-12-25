# ローカルで本番相当のアプリを動かす

AWS の本番ができるまでのつなぎとして、PC で本番相当（prod プロファイル、コンテナのイメージ）のアプリを動かし、実際に使うための手順。判断の正本は [ADR-0026](../adr/0026-local-production-like-deployment.md)、方針は `.kiro/steering/deployment.md` の「ローカルでの常用」。

## 構成

| 項目 | 内容 |
|---|---|
| 置き場所 | `deploy/local/`（`compose.yaml`、`deploy.ps1`、`.env`、`backups/`） |
| compose のプロジェクト | `letsgofishing-deploy`（開発用のルートの `compose.yaml` とは別） |
| アプリ | イメージ `letsgofishing:<コミット SHA の先頭 12 文字>`。動かすイメージに `letsgofishing:deployed` のタグを付ける。prod プロファイル、メモリ 1 GB |
| URL | http://127.0.0.1:18080 （この PC からだけ開ける） |
| DB | PostgreSQL 17.12。ボリューム `letsgofishing-deploy_db-data`。ホストにポートを出さない |
| 自動起動 | `restart: unless-stopped`。Docker が起動したらアプリと DB も立ち上がる |
| ダンプ | 既定で `deploy/local/backups/`（追跡しない）。新しいほうから 10 件を残す |

開発の `./gradlew bootRun`（8080、ルートの `compose.yaml` の DB）とは、ポートも DB も分かれているので、同時に動かせる。

## 必要なもの

- Docker（Rancher Desktop）と Docker Compose v2.24 以上（`env_file` の `required` を使う）
- PowerShell 7 以上（`pwsh`）
- JDK 25（イメージを作るときに Gradle が使う）

## .env を作る

`deploy/local/.env` に DB のパスワードを書く。`.env` は `.gitignore` で追跡から外している。ないと、`deploy.ps1` も `docker compose` も起動に失敗する。

```powershell
$pw = -join ((48..57) + (65..90) + (97..122) | Get-Random -Count 24 | ForEach-Object { [char]$_ })
Set-Content deploy/local/.env "DB_PASSWORD=$pw" -Encoding utf8NoBOM
```

- パスワードは最初の起動で DB に設定される。あとから `.env` だけを変えても DB のパスワードは変わらず、アプリがつながらなくなる
- 書けるキー:

| キー | 必須 | 内容 |
|---|---|---|
| `DB_PASSWORD` | はい | DB のパスワード |
| `BACKUP_DIR` | いいえ | ダンプの置き場所。既定は `deploy/local/backups/`。ディスクの故障に備えるなら、同期されるフォルダ（OneDrive など）を指定する |
| `LETSGOFISHING_COMPARISON_*` | いいえ | 比較画面の設定を既定値から変えるとき。書き方は [comparison-settings.md](comparison-settings.md) の「本番での変え方」と同じ（ADR-0025） |

## Rancher Desktop を自動で起動する

PC の再起動のあとも使えるように、Rancher Desktop の設定（Preferences）の Application で、ログイン時に自動で起動する設定（Automatically start at login）を有効にする。Rancher Desktop が起動すると、`restart: unless-stopped` でアプリと DB も立ち上がる。

## デプロイする（初回も同じ）

master にマージしたあと、リポジトリのルートで実行する。

```powershell
pwsh deploy/local/deploy.ps1
```

次を順に行う。どこかで失敗すると止まる。

1. master を最新にする（`git pull --ff-only origin master`）。master でないとき、作業ツリーに変更があるときは止まる
2. DB のダンプを取り、古いダンプを消して 10 件にする（初回は空の DB のダンプになる）
3. `./gradlew bootBuildImage` でイメージを作る（同じコミットのイメージがあれば作り直さない）。初回はビルダーの取得で数分かかる
4. `letsgofishing:deployed` のタグを付け替え、`docker compose up -d` で起動し直す。起動時に Flyway がマイグレーションを当てる
5. http://127.0.0.1:18080/actuator/health が `UP` になるまで最大 3 分待つ。ならなければ、アプリのログの末尾を出して失敗する

## 状態とログを見る

```powershell
docker compose -f deploy/local/compose.yaml ps
docker images letsgofishing                                   # 残っているタグ（deployed と同じ IMAGE ID が今動いている版）

# ログは JSON（ECS 形式）。PowerShell で読みやすくする
docker compose -f deploy/local/compose.yaml logs --no-log-prefix --tail 100 app |
    ConvertFrom-Json | Select-Object '@timestamp', @{ n = 'level'; e = { $_.log.level } }, message
```

## 止める・起動する

```powershell
docker compose -f deploy/local/compose.yaml stop    # 止める。自分で止めたので、Docker を起動し直しても立ち上がらない
docker compose -f deploy/local/compose.yaml start   # 起動する
```

## 戻す

### 前の版のイメージで起動し直す

マイグレーションは後方互換にしてあるので（ADR-0016）、古いイメージでも新しいスキーマで動く。

```powershell
docker images letsgofishing                        # 戻したい版のタグ（コミット SHA）を確かめる
pwsh deploy/local/deploy.ps1 -Tag <コミット SHA の先頭 12 文字>
```

`-Tag` を付けると、master の更新とイメージの作成を飛ばす。ダンプは取る。

### ダンプから DB を戻す

データの破損などで、イメージを戻しても直らないときに使う。ダンプを取った時点より後に入れたデータは失われる。

```powershell
$dump = 'deploy/local/backups/letsgofishing-<日時>.dump'   # 戻したいダンプ
docker compose -f deploy/local/compose.yaml stop app
docker compose -f deploy/local/compose.yaml cp $dump db:/tmp/restore.dump
docker compose -f deploy/local/compose.yaml exec -T db pg_restore -U letsgofishing -d letsgofishing --clean --if-exists /tmp/restore.dump
docker compose -f deploy/local/compose.yaml exec -T db rm /tmp/restore.dump
docker compose -f deploy/local/compose.yaml start app
```

## AWS へ移したあとの片付け

AWS の本番が動き始めたら、ローカルの常用をやめる（ADR-0026 の「見直す条件」）。

1. `pwsh deploy/local/deploy.ps1 -Tag <今の版>` で最後のダンプを取る
2. そのダンプを RDS に `pg_restore` で入れ、本番で釣り場データを確かめる
3. コンテナとボリュームとイメージを消す（**ボリュームを消すと元に戻せない**。2 を確かめてから行う）

   ```powershell
   docker compose -f deploy/local/compose.yaml down --volumes
   docker images letsgofishing -q | Sort-Object -Unique | ForEach-Object { docker rmi -f $_ }
   ```
