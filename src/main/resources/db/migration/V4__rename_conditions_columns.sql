-- 用語集に合わせて、予報のキャッシュと観測地点マスタの列名を略さない名前にする（ubiquitous-language の改名 R15、R16）
-- 列名の変更だけで値は移さない。キャッシュの行と観測地点マスタの 239 件はそのまま残る
-- 制約名は V2・V3 で付けた名前（pg_constraint で確認済み）。主キー（forecast_cache_pkey、tide_station_pkey）は列名を含まないので変えない
ALTER TABLE forecast_cache RENAME COLUMN lat_key TO latitude_key;
ALTER TABLE forecast_cache RENAME COLUMN lon_key TO longitude_key;

ALTER TABLE tide_station RENAME COLUMN latitude_deg TO latitude_degrees;
ALTER TABLE tide_station RENAME COLUMN latitude_min TO latitude_minutes;
ALTER TABLE tide_station RENAME COLUMN longitude_deg TO longitude_degrees;
ALTER TABLE tide_station RENAME COLUMN longitude_min TO longitude_minutes;

ALTER TABLE tide_station RENAME CONSTRAINT tide_station_latitude_deg_check TO tide_station_latitude_degrees_check;
ALTER TABLE tide_station RENAME CONSTRAINT tide_station_latitude_min_check TO tide_station_latitude_minutes_check;
ALTER TABLE tide_station RENAME CONSTRAINT tide_station_longitude_deg_check TO tide_station_longitude_degrees_check;
ALTER TABLE tide_station RENAME CONSTRAINT tide_station_longitude_min_check TO tide_station_longitude_minutes_check;
