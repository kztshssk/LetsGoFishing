# 都道府県の区域の境界データを作る手順

`src/main/resources/spots/prefecture-areas.geojson`（地図の初期範囲で、現在地が属する都道府県の区域を判定するための多角形。spot-registry 要件 9.3）を作る手順。生成物なので、GeoJSON は手で編集せず、`build.sh` で作り直す。判断の理由は [ADR-0027](../../docs/adr/0027-prefecture-boundaries-bundled.md)。

## 入手元

| 項目 | 内容 |
|---|---|
| データ | Natural Earth 1:10m Cultural Vectors「Admin 1 – States, Provinces」（`ne_10m_admin_1_states_provinces`） |
| 配布ページ | https://www.naturalearthdata.com/downloads/10m-cultural-vectors/10m-admin-1-states-provinces/ |
| 取得する URL | https://naciscdn.org/naturalearth/10m/cultural/ne_10m_admin_1_states_provinces.zip |
| 版 | 5.1.1（zip の中の `ne_10m_admin_1_states_provinces.VERSION.txt`） |
| 取得日 | 2026-12-25 |
| 利用条件 | パブリックドメイン。出典の表示は要らない |
| 加工の道具 | mapshaper 0.8.21（npm。`build.sh` で版を固定する） |

取得する URL は版を含まず、常に最新の版が返る。`build.sh` は zip の版が上の版と違えば止まる。版を上げるときは、`build.sh` の `NATURAL_EARTH_VERSION` とこの表を直し、下の「区域の分け方」と「Natural Earth のデータを直すところ」を見直す。

## 前提

- Node.js（`node` と `npm`）。mapshaper の実行と、書き出したデータの確認に使う
- `curl`、`unzip`、bash（Windows では Git Bash）

Gradle のビルドとアプリの実行には入れない。境界データを作り直す開発者だけが手で実行する。

## 作り直す手順

リポジトリのルートで実行する。

```bash
# Natural Earth を取得して作り直す
tools/prefecture-areas/build.sh

# 取得済みの zip から作り直す
tools/prefecture-areas/build.sh path/to/ne_10m_admin_1_states_provinces.zip

# 同梱したデータを確かめるだけ（作り直さない）
tools/prefecture-areas/build.sh --check
```

取得した zip と mapshaper は一時ディレクトリに置き、終わったら消す。リポジトリには残らない。

`build.sh` は次の順に処理する。

1. `iso_3166_2` が `JP-01`〜`JP-47` の地物（47 都道府県）を抜き出す
2. 島ごとに分ける（`-explode`）
3. 形を保って簡略化する（`-simplify 50% keep-shapes`）。`keep-shapes` は地物ごとに働くので、小さな島を消さないよう、島に分けてから簡略化する
4. 島ごとに、都道府県と区域を割り当てる（下の表）
5. 都道府県と区域ごとに、島を1つの地物にまとめる（`-dissolve ... multipart`。形は変えない）
6. 属性を `prefectureCode`（`"01"`〜`"47"`）、`prefectureName`（例: `東京都`）、`areaName`（分けない区域は `null`）だけにし、都道府県コードと区域の名前の順に並べて、座標を 0.00001 度（約 1m）に丸めて書き出す
7. 書き出したデータを確かめる。違っていれば止まり、GeoJSON を置き換えない
   - 47 都道府県のコードがそろい、名前が JIS X 0401 の名前と一致する
   - 東京都が3区域、鹿児島県が2区域、沖縄県が3区域、ほかが1区域ずつ（地物は 52 件）
   - 形が `Polygon` か `MultiPolygon` で、環が閉じ、点が4つ以上ある
   - 代表的な地点（東京駅、八丈島、父島、鹿児島市、奄美大島、与論島、沖縄市、石垣島、南大東島）が期待する区域に入る
   - ファイルが 1MB（1,048,576 バイト）以下

座標は [経度, 緯度] の順（GeoJSON の決まり）。

## 区域の分け方

本土から遠く離れた島々を持つ都道府県は、本土の側と島々を別の区域に分ける（要件 9.3 のただし書き）。島ごとの代表点（mapshaper の `this.innerX`・`this.innerY`。島の内側にある点）の緯度・経度で割り当てる。

| 都道府県 | 区域（`areaName`） | 割り当て |
|---|---|---|
| 東京都 | 本土（`null`） / 伊豆諸島 / 小笠原諸島 | 緯度 35.0 以上 → 本土、28.0 以上 35.0 未満 → 伊豆諸島、28.0 未満 → 小笠原諸島 |
| 鹿児島県 | 本土（`null`） / トカラ列島・奄美群島 | 緯度 30.1 以上 → 本土（甑島・種子島・屋久島・三島村を含む）、30.1 未満 → トカラ列島・奄美群島 |
| 沖縄県 | 沖縄諸島 / 宮古・八重山諸島 / 大東諸島 | 経度 126.0 未満 → 宮古・八重山諸島、130.0 以上 → 大東諸島、それ以外 → 沖縄諸島 |
| ほかの 44 道府県 | 分けない（`null`） | 全体を1つの区域にする |

## Natural Earth のデータを直すところ

- **奄美群島**: 版 5.1.1 では、奄美群島（喜界島・奄美大島・徳之島・沖永良部島・与論島）が沖縄県（`JP-47`）の地物に入っている。沖縄県の島のうち、代表点が経度 128.3 以上かつ緯度 27.0 以上のものを鹿児島県（`46`）に移す。与論島（経度 128.42、緯度 27.04）は移し、沖縄県の硫黄鳥島（128.22、27.86）と伊平屋島（127.97、27.05）は残る

## 知っておくこと

- 縮尺が 1/1000 万なので海岸線が粗い。海岸のすぐそばの地点（たとえば鹿児島市の海沿い）は、どの区域にも入らないことがある。そのときは日本全体のまま開く（要件 9.6）
- Natural Earth は実効支配に沿った境界を既定とするので、北方領土は北海道に入っていない
- 尖閣諸島は沖縄県の地物に入っており、宮古・八重山諸島の区域に含まれる。区域の範囲の北の端は北緯 25.9 度付近になる
- 沖ノ鳥島はデータに入っていない。南鳥島は小笠原諸島の区域に入る
