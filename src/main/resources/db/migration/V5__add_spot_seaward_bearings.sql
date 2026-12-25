-- 釣り場が海側の方位を 1〜4 つ持てるように、方位の並びの列を足す（spot-registry 要件 3.17、design「方位の列の移行」）
-- 無停止のデプロイのため、古い列 seaward_bearing_deg は残す。この改訂のコードは両方の列を書き、古い列には最も小さい方位を書く
-- 旧バージョンのタスクは古い列だけを書くので、トリガーで新しい列をそろえる。古い列とトリガーの削除は後の作業（チケット #64）
ALTER TABLE spot ADD COLUMN seaward_bearings_deg smallint[];

-- 既存の釣り場の方位を、ただ 1 つの方位として引き継ぐ
UPDATE spot SET seaward_bearings_deg = ARRAY[seaward_bearing_deg];

-- 旧バージョンの登録（新しい列を含まない INSERT）と編集（古い列だけの UPDATE）で、新しい列を ARRAY[古い列] にそろえる
-- 両方の列を書く UPDATE と、方位を変えない UPDATE では新しい列に触れない
CREATE FUNCTION spot_sync_seaward_bearings() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.seaward_bearings_deg IS NULL THEN
            NEW.seaward_bearings_deg := ARRAY[NEW.seaward_bearing_deg];
        END IF;
    ELSIF NEW.seaward_bearing_deg IS DISTINCT FROM OLD.seaward_bearing_deg
            AND NEW.seaward_bearings_deg IS NOT DISTINCT FROM OLD.seaward_bearings_deg THEN
        NEW.seaward_bearings_deg := ARRAY[NEW.seaward_bearing_deg];
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER spot_sync_seaward_bearings_trg
    BEFORE INSERT OR UPDATE ON spot
    FOR EACH ROW EXECUTE FUNCTION spot_sync_seaward_bearings();

-- NOT NULL の検査は BEFORE のトリガーの後に行われるので、旧バージョンの INSERT も通る
-- 方位の値の重複と並び順はドメインと入力の検証で守り、DB では数・NULL の要素・範囲だけを守る
ALTER TABLE spot ALTER COLUMN seaward_bearings_deg SET NOT NULL;
ALTER TABLE spot ADD CONSTRAINT spot_seaward_bearings_deg_check CHECK (
    cardinality(seaward_bearings_deg) BETWEEN 1 AND 4
    AND array_position(seaward_bearings_deg, NULL) IS NULL
    AND 0 <= ALL (seaward_bearings_deg)
    AND 359 >= ALL (seaward_bearings_deg)
);
