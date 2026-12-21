package com.letsgofishing.comparison;

/// 表示間隔。列にする時刻の間隔で、0 時から数えてこの時間の倍数の時刻だけを列にする。
public enum TimeInterval {
    /// 1 時間ごと。既定値。
    HOURLY("1h", 1),
    /// 3 時間ごと。
    EVERY_THREE_HOURS("3h", 3);

    private final String id;
    private final int hours;

    TimeInterval(String id, int hours) {
        this.id = id;
        this.hours = hours;
    }

    /// URL のクエリ（`interval`）の値。利用者のブックマークに残るので変えない（naming.md「外部の契約」）。
    public String id() {
        return id;
    }

    /// 列の時刻の間隔（時間）。
    public int hours() {
        return hours;
    }
}
