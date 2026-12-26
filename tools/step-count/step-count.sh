#!/usr/bin/env bash
# ステップ数（論理行。空行とコメントだけの行を除いた行）を cloc で数え、git の履歴から計算し直す。
# 結果は保存せず、閾値で失敗にもしない。数え方・範囲・単位の理由は ADR-0031、使い方は docs/operations/step-count.md。
#
# 使い方（リポジトリのどこからでも）:
#   tools/step-count/step-count.sh snapshot [ref]              ref の時点の総ステップ数（省略時は HEAD）
#   tools/step-count/step-count.sh pr <番号>                   PR の新規・修正・削除のステップ数
#   tools/step-count/step-count.sh report <開始日> <終了日>    期間の不具合の密度とテストの比率（日付は YYYY-MM-DD）
#
# 出力は Markdown の表（CI ではそのままジョブのサマリーに出す）。
# 前提: bash（Windows では Git Bash）、git、perl、curl、tar、sha256sum。pr と report は gh も使う
# （GitHub Actions の pull_request のイベントで pr を動かすときは、gh の代わりにイベントの内容を読む）
set -euo pipefail

# cloc の版とハッシュ（GitHub Releases の cloc-<版>.pl の SHA-256）。ここを正本とする。版を上げたら両方を直す
readonly CLOC_VERSION=2.12
readonly CLOC_SHA256=621592d34f835ef178115a1643f15ebc8e73ec1d47b5484c46376fc15b78f03e
readonly CLOC_URL="https://github.com/AlDanial/cloc/releases/download/v$CLOC_VERSION/cloc-$CLOC_VERSION.pl"

# 数える範囲（ADR-0031）。本番は src/main、テストは src/test と src/e2eTest。言語は拡張子で決める
readonly SOURCE_DIRS=(src/main src/test src/e2eTest)
readonly EXTENSIONS=java,html,js,css,sql
# 期間の集計で本番のステップ数を取る枝
readonly MAIN_REF=origin/main

usage() {
  sed -n '5,8p' "$0" | sed 's/^# \{0,1\}//' >&2
  exit 2
}

repo_root="$(git rev-parse --show-toplevel)"
cd "$repo_root"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# cloc を作業用のディレクトリに取得し、ハッシュを確かめる
fetch_cloc() {
  curl -fsSL -o "$work/cloc.pl" "$CLOC_URL"
  local actual
  actual="$(sha256sum "$work/cloc.pl" | cut -d ' ' -f 1)"
  if [[ "$actual" != "$CLOC_SHA256" ]]; then
    echo "cloc $CLOC_VERSION の SHA-256 が一致しない: $actual（期待: $CLOC_SHA256）" >&2
    exit 1
  fi
}

cloc() {
  perl "$work/cloc.pl" --quiet --skip-uniqueness --include-ext="$EXTENSIONS" "$@"
}

# rev の時点の、数える範囲のファイルを dest に展開する。3 つめの引数（ファイルの一覧のファイル）があれば、そのファイルだけに絞る。
# ファイルが多くてもコマンドラインの長さの上限に当たらないよう、一時的なインデックスから一覧を標準入力で渡して書き出す
extract() {
  local rev="$1" dest="$2" only="${3:-}" index="$work/index-$RANDOM"
  mkdir -p "$dest"
  # Git for Windows の git は Windows の形のパスを受け取る
  local prefix
  prefix="$(cygpath -m "$dest" 2>/dev/null || echo "$dest")/"
  GIT_INDEX_FILE="$index" git read-tree "$rev"
  GIT_INDEX_FILE="$index" git ls-files -- "${SOURCE_DIRS[@]}" \
    | { if [[ -n "$only" ]]; then grep -Fx -f "$only" || true; else cat; fi; } \
    | GIT_INDEX_FILE="$index" git checkout-index --prefix="$prefix" --stdin
}

# rev の時点のファイルごとのステップ数を CSV（language,filename,blank,comment,code）で out に書く
count_files() {
  local rev="$1" out="$2" dir="$work/tree-$RANDOM"
  extract "$rev" "$dir"
  if [[ -d "$dir/src" ]]; then
    (cd "$dir" && cloc --by-file --csv src) >"$out"
  else
    : >"$out"
  fi
}

# 集計して Markdown の表を出す。モードは snapshot・diff・report
aggregate() {
  perl - "$@" <<'PERL'
use strict;
use warnings;
use utf8;
binmode STDOUT, ':encoding(UTF-8)';

my @AREAS = qw(core spots conditions comparison);
my %AREA = map { $_ => 1 } @AREAS;
my $NO_AREA = '領域なし';
my @AREA_ORDER = (@AREAS, $NO_AREA);
my %LANG = (java => 'Java', html => 'HTML', js => 'JavaScript', css => 'CSS', sql => 'SQL');
my @LANG_ORDER = qw(Java HTML JavaScript CSS SQL);
my @KINDS = qw(本番 テスト);

# パスから区分（本番・テスト）、領域、言語を決める。数える範囲の外なら空を返す
sub classify {
  my ($path) = @_;
  $path =~ s{^(?:old|new)/}{};
  my ($top) = $path =~ m{^src/([^/]+)/} or return;
  my $kind = $top eq 'main' ? '本番' : ($top eq 'test' || $top eq 'e2eTest') ? 'テスト' : return;
  my ($ext) = $path =~ /\.([^.\/]+)$/ or return;
  my $lang = $LANG{lc $ext} or return;
  # Java はパッケージの最上位、ほか（templates、static など）は最初に現れる領域の名前のディレクトリ
  my $area = $NO_AREA;
  if ($path =~ m{/java/com/letsgofishing/([^/]+)/}) {
    $area = $AREA{$1} ? $1 : $NO_AREA;
  } else {
    my @dirs = split m{/}, $path;
    pop @dirs;
    for (@dirs) { if ($AREA{$_}) { $area = $_; last } }
  }
  return ($kind, $area, $lang);
}

sub read_csv {
  my ($file) = @_;
  open my $fh, '<:encoding(UTF-8)', $file or die "$file: $!";
  my @rows;
  while (my $line = <$fh>) {
    chomp $line;
    $line =~ s/\r$//;
    next if $line eq '' || $line =~ /^(?:language|File),/;
    push @rows, [split /\s*,\s*/, $line, -1];
  }
  return @rows;
}

sub num { my ($n) = @_; 1 while $n =~ s/^(\d+)(\d{3})/$1,$2/; return $n }
sub row { return '| ' . join(' | ', @_) . " |\n" }
sub header {
  my @cols = @_;
  return row(@cols) . '|' . join('|', map { $_ eq $cols[0] ? '---' : '---:' } @cols) . "|\n";
}

# 総ステップ数: totals{key}{kind} = [files, code, physical]
sub snapshot_totals {
  my ($file) = @_;
  my (%total, %by_area, %by_lang);
  for my $r (read_csv($file)) {
    my (undef, $path, $blank, $comment, $code) = @$r;
    my ($kind, $area, $lang) = classify($path) or next;
    my @v = (1, $code, $blank + $comment + $code);
    for my $t ($total{$kind} //= [0, 0, 0], $by_area{$area}{$kind} //= [0, 0, 0], $by_lang{$lang}{$kind} //= [0, 0, 0]) {
      $t->[$_] += $v[$_] for 0 .. 2;
    }
  }
  return (\%total, \%by_area, \%by_lang);
}

sub print_snapshot {
  my ($file) = @_;
  my ($total, $by_area, $by_lang) = snapshot_totals($file);
  print "### 全体\n\n", header('区分', 'ファイル', 'ステップ', '物理行（参考）');
  my @sum = (0, 0, 0);
  for my $kind (@KINDS) {
    my $t = $total->{$kind} // [0, 0, 0];
    $sum[$_] += $t->[$_] for 0 .. 2;
    print row($kind, map { num($_) } @$t);
  }
  print row('合計', map { num($_) } @sum), "\n";
  for ([領域 => $by_area, \@AREA_ORDER], [言語 => $by_lang, \@LANG_ORDER]) {
    my ($label, $table, $order) = @$_;
    print "### ${label}ごと\n\n", header($label, '本番のステップ', '本番の物理行（参考）', 'テストのステップ', 'テストの物理行（参考）');
    for my $key (grep { $table->{$_} } @$order) {
      print row($key, map { my $t = $table->{$key}{$_} // [0, 0, 0]; (num($t->[1]), num($t->[2])) } @KINDS);
    }
    print "\n";
  }
}

sub print_diff {
  my ($file) = @_;
  # cloc --diff --by-file --csv の列は、File に続いて blank・comment・code の順に、
  # それぞれ == （同じ）、!= （修正）、+ （新規）、- （削除）の 4 列が並ぶ
  my %group_start = (blank => 0, comment => 4, code => 8);
  my %offset = (same => 0, modified => 1, added => 2, removed => 3);
  my @changes = qw(added modified removed);
  my (%total, %by_area, %by_lang);
  for my $r (read_csv($file)) {
    my ($path, @n) = @$r;
    my ($kind, $area, $lang) = classify($path) or next;
    my $count = sub { my ($group, $change) = @_; $n[$group_start{$group} + $offset{$change}] };
    # [新規, 修正, 削除] のステップ（code）と物理行（blank + comment + code）
    my @code = map { $count->('code', $_) } @changes;
    my @physical = map { my $c = $_; $count->('blank', $c) + $count->('comment', $c) + $count->('code', $c) } @changes;
    next unless grep { $_ } @code, @physical;
    for my $t ($total{$kind} //= [(0) x 6], $by_area{$area}{$kind} //= [(0) x 6], $by_lang{$lang}{$kind} //= [(0) x 6]) {
      $t->[$_] += $code[$_] for 0 .. 2;
      $t->[$_ + 3] += $physical[$_] for 0 .. 2;
    }
  }
  my $cells = sub { my ($t) = @_; (map({ num($_) } @$t[0 .. 2]), join(' / ', map { num($_) } @$t[3 .. 5])) };
  my @cols = ('新規', '修正', '削除', '物理行（参考。新規 / 修正 / 削除）');
  print "### 全体\n\n", header('区分', @cols);
  my @sum = (0) x 6;
  for my $kind (@KINDS) {
    my $t = $total{$kind} // [(0) x 6];
    $sum[$_] += $t->[$_] for 0 .. 5;
    print row($kind, $cells->($t));
  }
  print row('合計', $cells->(\@sum)), "\n";
  for ([領域 => \%by_area, \@AREA_ORDER], [言語 => \%by_lang, \@LANG_ORDER]) {
    my ($label, $table, $order) = @$_;
    print "### ${label}ごと\n\n";
    my @keys = grep { $table->{$_} } @$order;
    unless (@keys) { print "数える範囲のファイルに変更はない。\n\n"; next }
    print header($label, '区分', @cols);
    for my $key (@keys) {
      for my $kind (grep { $table->{$key}{$_} } @KINDS) {
        print row($key, $kind, $cells->($table->{$key}{$kind}));
      }
    }
    print "\n";
  }
}

sub print_report {
  my ($file, @bug_counts) = @_;
  my %bugs = map { split /=/, $_, 2 } @bug_counts;
  my ($total, $by_area) = snapshot_totals($file);
  my $code = sub { my ($t, $kind) = @_; ($t->{$kind} // [0, 0, 0])->[1] };
  my $density = sub { my ($n, $steps) = @_; $steps ? sprintf('%.2f', $n / ($steps / 1000)) : '-' };
  my $ratio = sub { my ($test, $main) = @_; $main ? sprintf('%.2f', $test / $main) : '-' };
  print "### 不具合の密度\n\n", header('領域', '不具合（件）', '本番のステップ', 'KLOC', '密度（件/KLOC）');
  for my $area (@AREAS) {
    my $steps = $code->($by_area->{$area} // {}, '本番');
    my $n = $bugs{$area} // 0;
    print row($area, $n, num($steps), sprintf('%.1f', $steps / 1000), $density->($n, $steps));
  }
  my $all = $code->($total, '本番');
  print row('全体', $bugs{all} // 0, num($all), sprintf('%.1f', $all / 1000), $density->($bugs{all} // 0, $all)), "\n";
  print "全体の件数は、領域のラベルが無い不具合も含む。領域のラベルが 2 つ以上ある不具合は、それぞれの領域で数える。\n\n";
  print "### テストの比率\n\n", header('領域', '本番のステップ', 'テストのステップ', '比率（テスト ÷ 本番）');
  for my $area (@AREA_ORDER) {
    my $t = $by_area->{$area} or next;
    print row($area, num($code->($t, '本番')), num($code->($t, 'テスト')), $ratio->($code->($t, 'テスト'), $code->($t, '本番')));
  }
  print row('全体', num($all), num($code->($total, 'テスト')), $ratio->($code->($total, 'テスト'), $all)), "\n";
}

my ($mode, @args) = @ARGV;
if ($mode eq 'snapshot') { print_snapshot(@args) }
elsif ($mode eq 'diff') { print_diff(@args) }
elsif ($mode eq 'report') { print_report(@args) }
else { die "unknown mode: $mode\n" }
PERL
}

# PR の本文から「## <見出し>」の欄の中身を 1 行で取り出す（HTML のコメントと空行を除く）。欄が無ければ「（欄なし）」
pr_field() {
  local body="$1" heading="$2"
  perl -CSA -Mutf8 -e '
    my ($body, $heading) = @ARGV;
    $body =~ s/\r//g;
    $body =~ s/<!--.*?-->//gs;
    if ($body =~ /^##\s+\Q$heading\E\s*\n(.*?)(?=^##\s|\z)/ms) {
      my $value = join " ", grep { /\S/ } map { s/^\s+|\s+$//gr } split /\n/, $1;
      print $value eq "" ? "（未記入）" : $value;
    } else {
      print "（欄なし）";
    }' "$body" "$heading"
}

cmd_snapshot() {
  local ref="${1:-HEAD}" sha
  sha="$(git rev-parse --verify "$ref^{commit}")"
  fetch_cloc
  count_files "$sha" "$work/files.csv"
  echo "## ステップ数（$ref の時点）"
  echo
  echo "- コミット: \`${sha:0:12}\`（$(git log -1 --format=%cd --date=format:'%Y-%m-%d %H:%M' "$sha")）"
  echo "- ステップは論理行（空行とコメントだけの行を除いた行）。cloc $CLOC_VERSION"
  echo
  aggregate snapshot "$work/files.csv"
}

cmd_pr() {
  local number="${1:?PR の番号を指定する}" title body base head range
  if [[ "${GITHUB_EVENT_NAME:-}" == pull_request && -n "${GITHUB_EVENT_PATH:-}" ]]; then
    # CI: イベントの内容を読む（gh と pull-requests の権限を使わない）。base と head の両方の履歴が要る
    local -a fields
    mapfile -t -d '' fields < <(perl -MJSON::PP -e '
      local $/; open my $fh, "<", $ARGV[0] or die; my $pr = decode_json(<$fh>)->{pull_request};
      binmode STDOUT, ":encoding(UTF-8)";
      print join "\0", $pr->{number}, $pr->{title}, $pr->{body} // "", $pr->{base}{sha}, $pr->{head}{sha};
      print "\0"' "$GITHUB_EVENT_PATH")
    if [[ "${fields[0]}" != "$number" ]]; then
      echo "イベントの PR（#${fields[0]}）と指定した番号（#$number）が違う" >&2
      exit 1
    fi
    title="${fields[1]}" body="${fields[2]}"
    head="${fields[4]}"
    base="$(git merge-base "${fields[3]}" "$head")"
    range="${base:0:12}..${head:0:12}（base と head の分岐点から head まで）"
  else
    local merge_commit state
    IFS=$'\t' read -r state merge_commit base head < <(gh pr view "$number" \
      --json state,mergeCommit,baseRefOid,headRefOid \
      --jq '[.state, (.mergeCommit.oid // ""), .baseRefOid, .headRefOid] | @tsv')
    title="$(gh pr view "$number" --json title --jq .title)"
    body="$(gh pr view "$number" --json body --jq .body)"
    if [[ "$state" == MERGED ]]; then
      git cat-file -e "$merge_commit^{commit}" 2>/dev/null || git fetch -q origin "$merge_commit"
      base="$(git rev-parse "$merge_commit^1")" head="$merge_commit"
      range="${base:0:12}..${head:0:12}（マージコミットとその 1 つめの親）"
    else
      git cat-file -e "$head^{commit}" 2>/dev/null || git fetch -q origin "refs/pull/$number/head"
      git cat-file -e "$base^{commit}" 2>/dev/null || git fetch -q origin "$base"
      base="$(git merge-base "$base" "$head")"
      range="${base:0:12}..${head:0:12}（base と head の分岐点から head まで。PR は $state）"
    fi
  fi

  fetch_cloc
  git diff --name-only --no-renames "$base" "$head" -- "${SOURCE_DIRS[@]}" >"$work/changed.txt"
  : >"$work/diff.csv"
  if [[ -s "$work/changed.txt" ]]; then
    extract "$base" "$work/old" "$work/changed.txt"
    extract "$head" "$work/new" "$work/changed.txt"
    (cd "$work" && cloc --by-file --csv --diff old new) >"$work/diff.csv"
  fi
  echo "## ステップ数の差分（PR #$number $title）"
  echo
  echo "- チケット: $(pr_field "$body" チケット)"
  echo "- spec: $(pr_field "$body" spec)"
  echo "- 比べたコミット: $range"
  echo "- ステップは論理行（空行とコメントだけの行を除いた行）。名前を変えたファイルは削除と新規に数える。cloc $CLOC_VERSION"
  echo
  aggregate diff "$work/diff.csv"
}

cmd_report() {
  local start="${1:?開始日（YYYY-MM-DD）を指定する}" end="${2:?終了日（YYYY-MM-DD）を指定する}"
  local tz sha
  tz="$(date +%:z)"
  git fetch -q origin main
  sha="$(git rev-list -1 --first-parent --before="$end 23:59:59 $tz" "$MAIN_REF")"
  if [[ -z "$sha" ]]; then
    echo "$end までに $MAIN_REF のコミットが無い" >&2
    exit 1
  fi
  # 期間内に起票された不具合（閉じたものも含む）を 1 件 1 行で、行の頭に # を付けて領域のラベルを並べる
  # （領域のラベルが無い不具合も空行にせず、1 件として数える）
  local labels
  labels="$(gh issue list --state all --label '種別:不具合' --limit 1000 \
    --search "created:${start}T00:00:00${tz}..${end}T23:59:59${tz}" \
    --json labels --jq '.[] | "# " + ([.labels[].name | select(startswith("領域:")) | ltrimstr("領域:")] | join(" "))')"
  local -a counts=("all=$(grep -c '^#' <<<"$labels" || true)")
  local area
  for area in core spots conditions comparison; do
    counts+=("$area=$(grep -cw -- "$area" <<<"$labels" || true)")
  done

  fetch_cloc
  count_files "$sha" "$work/files.csv"
  echo "## 品質指標（$start 〜 $end）"
  echo
  echo "- 不具合: 期間内に起票された \`種別:不具合\` の Issue（閉じたものも含む）"
  echo "- 本番のステップ数: 期間の終わりの時点の $MAIN_REF（\`${sha:0:12}\`、$(git log -1 --format=%cd --date=format:'%Y-%m-%d %H:%M' "$sha")）"
  echo "- ステップは論理行（空行とコメントだけの行を除いた行）。cloc $CLOC_VERSION"
  echo
  aggregate report "$work/files.csv" "${counts[@]}"
}

case "${1:-}" in
  snapshot) shift; cmd_snapshot "$@" ;;
  pr) shift; cmd_pr "$@" ;;
  report) shift; cmd_report "$@" ;;
  *) usage ;;
esac
