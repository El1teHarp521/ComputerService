CREATE TABLE daily_workload_stats (
    id bigserial PRIMARY KEY,
    stat_date date NOT NULL UNIQUE,
    requests_count integer NOT NULL CHECK (requests_count >= 0),
    active_count integer NOT NULL CHECK (active_count >= 0),
    urgent_count integer NOT NULL CHECK (urgent_count >= 0),
    avg_cost numeric(10,2) NOT NULL CHECK (avg_cost >= 0),
    workload_percent numeric(5,2) NOT NULL CHECK (workload_percent BETWEEN 0 AND 100)
);

WITH dates AS (
    SELECT (now() AT TIME ZONE 'UTC')::date - 84 + i AS day, i
    FROM generate_series(0, 83) AS s(i)
), arrivals AS (
    SELECT *, round((CASE WHEN extract(isodow FROM day) <= 5 THEN 17 ELSE 6 END)
                    + i * 0.055 + 2 * sin(i * 1.7))::integer AS incoming
    FROM dates
), stats AS (
    SELECT *, round(incoming * 0.8 + 2 * cos(i))::integer AS active,
              round(incoming * 0.16)::integer AS urgent
    FROM arrivals
)
INSERT INTO daily_workload_stats(stat_date, requests_count, active_count, urgent_count, avg_cost, workload_percent)
SELECT day, incoming, active, urgent, round((2600 + 450 * sin(i * 0.4) + 7 * i)::numeric, 2),
       least(100, 2 * incoming + 1.5 * active + 2 * urgent)
FROM stats;
