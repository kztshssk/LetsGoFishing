#!/usr/bin/env bash
# 都道府県の区域の境界データ（src/main/resources/spots/prefecture-areas.geojson）を作り直す。
# 開発者が手で実行する。Gradle のビルドとアプリの実行には入れない。手順と区域の分け方は README.md。
#
# 使い方:
#   tools/prefecture-areas/build.sh                 Natural Earth を取得してデータを作り、確かめる
#   tools/prefecture-areas/build.sh <zip のパス>    取得済みの Natural Earth の zip からデータを作り、確かめる
#   tools/prefecture-areas/build.sh --check         同梱したデータを確かめるだけ（作り直さない）
#
# 前提: Node.js（node と npm）、curl、unzip
set -euo pipefail

# 版を固定する。変えたら README.md の「入手元」も直す
readonly MAPSHAPER_VERSION=0.8.21
readonly NATURAL_EARTH_VERSION=5.1.1
readonly NATURAL_EARTH_URL=https://naciscdn.org/naturalearth/10m/cultural/ne_10m_admin_1_states_provinces.zip
readonly NATURAL_EARTH_NAME=ne_10m_admin_1_states_provinces

# 簡略化で残す点の割合（形を保つ keep-shapes と合わせて使う）と、座標の桁（度。0.00001 度は約 1m）
readonly SIMPLIFY_PERCENTAGE=50%
readonly COORDINATE_PRECISION=0.00001
# ファイルの大きさの上限（バイト）
readonly MAX_BYTES=1048576

script_dir="$(cd "$(dirname "$0")" && pwd)"
repo_root="$(cd "$script_dir/../.." && pwd)"
readonly output="$repo_root/src/main/resources/spots/prefecture-areas.geojson"

# 書き出した GeoJSON を確かめる。違っていれば理由を出して 1 で終わる
verify() {
  local file="$1"
  if [[ ! -f "$file" ]]; then
    echo "確認に失敗: ファイルがない: $file" >&2
    return 1
  fi
  node - "$file" "$MAX_BYTES" <<'JS'
const fs = require("fs");
const [file, maxBytesText] = process.argv.slice(2);
const maxBytes = Number(maxBytesText);
const errors = [];

// JIS X 0401 の都道府県コードと名前
const prefectureNames = [
  "北海道", "青森県", "岩手県", "宮城県", "秋田県", "山形県", "福島県",
  "茨城県", "栃木県", "群馬県", "埼玉県", "千葉県", "東京都", "神奈川県",
  "新潟県", "富山県", "石川県", "福井県", "山梨県", "長野県", "岐阜県",
  "静岡県", "愛知県", "三重県", "滋賀県", "京都府", "大阪府", "兵庫県",
  "奈良県", "和歌山県", "鳥取県", "島根県", "岡山県", "広島県", "山口県",
  "徳島県", "香川県", "愛媛県", "高知県", "福岡県", "佐賀県", "長崎県",
  "熊本県", "大分県", "宮崎県", "鹿児島県", "沖縄県",
];
// 分ける都道府県の区域の名前（null は本土の側。README.md の表）
const splitAreas = {
  "13": [null, "伊豆諸島", "小笠原諸島"],
  "46": [null, "トカラ列島・奄美群島"],
  "47": ["沖縄諸島", "宮古・八重山諸島", "大東諸島"],
};
// 代表的な地点（緯度, 経度）と、入るはずの区域
const samplePoints = [
  ["東京駅", 35.681, 139.767, "13", null],
  ["八丈島", 33.11, 139.79, "13", "伊豆諸島"],
  ["父島", 27.07, 142.23, "13", "小笠原諸島"],
  ["鹿児島市", 31.58, 130.53, "46", null],
  ["奄美大島", 28.38, 129.49, "46", "トカラ列島・奄美群島"],
  ["与論島", 27.04, 128.42, "46", "トカラ列島・奄美群島"],
  ["沖縄市", 26.33, 127.8, "47", "沖縄諸島"],
  ["石垣島", 24.4, 124.18, "47", "宮古・八重山諸島"],
  ["南大東島", 25.85, 131.24, "47", "大東諸島"],
];

const size = fs.statSync(file).size;
if (size > maxBytes) errors.push(`ファイルが ${size} バイトで、上限の ${maxBytes} バイトを超える`);

const collection = JSON.parse(fs.readFileSync(file, "utf8"));
if (collection.type !== "FeatureCollection") errors.push(`type が FeatureCollection でない: ${collection.type}`);
const features = collection.features ?? [];

const polygonsOf = (geometry) =>
  geometry.type === "Polygon" ? [geometry.coordinates] : geometry.coordinates;

const areasByCode = new Map();
for (const feature of features) {
  const p = feature.properties ?? {};
  const keys = Object.keys(p).sort().join(",");
  if (keys !== "areaName,prefectureCode,prefectureName") {
    errors.push(`属性が prefectureCode・prefectureName・areaName でない: ${keys}`);
    continue;
  }
  const index = Number(p.prefectureCode) - 1;
  if (!/^\d{2}$/.test(p.prefectureCode) || index < 0 || index >= 47) {
    errors.push(`都道府県コードが 01〜47 でない: ${p.prefectureCode}`);
    continue;
  }
  if (p.prefectureName !== prefectureNames[index]) {
    errors.push(`${p.prefectureCode} の名前が ${prefectureNames[index]} でない: ${p.prefectureName}`);
  }
  const type = feature.geometry?.type;
  if (type !== "Polygon" && type !== "MultiPolygon") {
    errors.push(`${p.prefectureCode} の形が Polygon・MultiPolygon でない: ${type}`);
    continue;
  }
  for (const polygon of polygonsOf(feature.geometry)) {
    for (const ring of polygon) {
      const first = ring[0];
      const last = ring[ring.length - 1];
      if (ring.length < 4 || first[0] !== last[0] || first[1] !== last[1]) {
        errors.push(`${p.prefectureCode} ${p.areaName} に閉じていない環か点が4つ未満の環がある`);
      }
    }
  }
  if (!areasByCode.has(p.prefectureCode)) areasByCode.set(p.prefectureCode, []);
  areasByCode.get(p.prefectureCode).push(p.areaName);
}

let expectedFeatures = 0;
for (let i = 0; i < 47; i++) {
  const code = String(i + 1).padStart(2, "0");
  const expected = splitAreas[code] ?? [null];
  expectedFeatures += expected.length;
  const actual = areasByCode.get(code);
  if (!actual) {
    errors.push(`都道府県コード ${code}（${prefectureNames[i]}）がない`);
    continue;
  }
  const show = (areas) => JSON.stringify([...areas].sort());
  if (show(actual) !== show(expected)) {
    errors.push(`${code} の区域が ${show(expected)} でない: ${show(actual)}`);
  }
}
if (features.length !== expectedFeatures) {
  errors.push(`地物が ${expectedFeatures} 件でない: ${features.length} 件`);
}

// 偶奇則で点が環に入るかを調べる（経度を x、緯度を y とする）
const ringContains = (ring, x, y) => {
  let inside = false;
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
    const [xi, yi] = ring[i];
    const [xj, yj] = ring[j];
    if (yi > y !== yj > y && x < ((xj - xi) * (y - yi)) / (yj - yi) + xi) inside = !inside;
  }
  return inside;
};
const featureContains = (feature, x, y) =>
  polygonsOf(feature.geometry).some(
    ([outer, ...holes]) => ringContains(outer, x, y) && !holes.some((hole) => ringContains(hole, x, y)),
  );
for (const [label, lat, lon, code, areaName] of samplePoints) {
  const found = features
    .filter((f) => f.geometry && featureContains(f, lon, lat))
    .map((f) => `${f.properties.prefectureCode}:${f.properties.areaName}`);
  const expected = `${code}:${areaName}`;
  if (found.length !== 1 || found[0] !== expected) {
    errors.push(`${label}（${lat}, ${lon}）が ${expected} に入らない: ${JSON.stringify(found)}`);
  }
}

if (errors.length > 0) {
  console.error("確認に失敗:");
  for (const error of errors) console.error(`  - ${error}`);
  process.exit(1);
}
console.log(`確認に成功: 都道府県 47、地物 ${features.length} 件、${size} バイト`);
JS
}

if [[ "${1:-}" == "--check" ]]; then
  verify "$output"
  exit
fi

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# Natural Earth を取得して展開する
zip="${1:-}"
if [[ -z "$zip" ]]; then
  zip="$work/$NATURAL_EARTH_NAME.zip"
  echo "Natural Earth を取得する: $NATURAL_EARTH_URL"
  curl -fsSL -o "$zip" "$NATURAL_EARTH_URL"
fi
mkdir "$work/source"
unzip -q "$zip" -d "$work/source"
version="$(tr -d '[:space:]' <"$work/source/$NATURAL_EARTH_NAME.VERSION.txt")"
if [[ "$version" != "$NATURAL_EARTH_VERSION" ]]; then
  echo "Natural Earth の版が $NATURAL_EARTH_VERSION でない: $version（版を上げるなら、このスクリプトと README.md の版を直し、区域の分け方を見直す）" >&2
  exit 1
fi

# 版を固定した mapshaper を作業用のディレクトリに入れる
echo "mapshaper $MAPSHAPER_VERSION を入れる"
npm install --silent --no-audit --no-fund --prefix "$work/tools" "mapshaper@$MAPSHAPER_VERSION" >/dev/null

# 都道府県の割り当て。Natural Earth は奄美群島（喜界島・奄美大島・徳之島・沖永良部島・与論島）を
# 沖縄県（JP-47）に入れているので、沖縄県の島のうち代表点が経度 128.3 以上かつ緯度 27.0 以上のものを
# 鹿児島県に移す（与論島 128.42, 27.04 は移し、硫黄鳥島 128.22, 27.86 と伊平屋島 127.97, 27.05 は沖縄県に残す）
prefecture_expression="moved = iso_3166_2 == 'JP-47' && this.innerX >= 128.3 && this.innerY >= 27.0,
  prefectureCode = moved ? '46' : iso_3166_2.substring(3),
  prefectureName = moved ? '鹿児島県' : name_ja"

# 区域の割り当て。島の代表点（this.innerY: 緯度、this.innerX: 経度）で決める。null は本土の側
area_expression="areaName = prefectureCode == '13'
    ? (this.innerY >= 35.0 ? null : this.innerY >= 28.0 ? '伊豆諸島' : '小笠原諸島')
  : prefectureCode == '46'
    ? (this.innerY >= 30.1 ? null : 'トカラ列島・奄美群島')
  : prefectureCode == '47'
    ? (this.innerX < 126.0 ? '宮古・八重山諸島' : this.innerX >= 130.0 ? '大東諸島' : '沖縄諸島')
  : null"

# 日本の抜き出し → 島ごとに分解 → 簡略化（形を保つ） → 都道府県と区域の割り当て → 区域ごとに結合
# → 属性をそろえて書き出す。keep-shapes は地物ごとに働くので、小さな島を残すために分解してから簡略化する
node "$work/tools/node_modules/mapshaper/bin/mapshaper" \
  -i "$work/source/$NATURAL_EARTH_NAME.shp" \
  -filter "iso_3166_2.length == 5 && iso_3166_2 >= 'JP-01' && iso_3166_2 <= 'JP-47'" \
  -explode \
  -simplify "$SIMPLIFY_PERCENTAGE" keep-shapes \
  -each "$prefecture_expression" \
  -each "$area_expression" \
  -dissolve prefectureCode,areaName copy-fields=prefectureName multipart \
  -filter-fields prefectureCode,prefectureName,areaName \
  -sort "prefectureCode + '|' + (areaName || '')" \
  -o "$work/prefecture-areas.geojson" format=geojson precision="$COORDINATE_PRECISION"

verify "$work/prefecture-areas.geojson"
mkdir -p "$(dirname "$output")"
cp "$work/prefecture-areas.geojson" "$output"
echo "書き出した: $output"
