package com.letsgofishing.comparison;

/// 表示範囲。選んだ日付のどの時刻を列にするか。
public enum TimeRange {
    /// 終日。0〜23 時のすべて。
    ALL_DAY("all"),
    /// 日中。運用者が設定ファイルで決める開始の時刻以上、終了の時刻以下。既定値。
    DAYTIME("daytime");

    private final String id;

    TimeRange(String id) {
        this.id = id;
    }

    /// URL のクエリ（`range`）の値。利用者のブックマークに残るので変えない（naming.md「外部の契約」）。
    public String id() {
        return id;
    }
}
