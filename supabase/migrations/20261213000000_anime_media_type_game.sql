-- Категория «Игры»: клиент синхронизирует записи с media_type = 'GAME'. Без этого ограничения upsert
-- такой строки отклоняется вместе со всей пачкой.
ALTER TABLE public.anime
    DROP CONSTRAINT IF EXISTS anime_media_type_check;

ALTER TABLE public.anime
    ADD CONSTRAINT anime_media_type_check
    CHECK (media_type IN ('ANIME', 'MANGA', 'MOVIE', 'SERIES', 'TV_SERIES', 'GAME'));

NOTIFY pgrst, 'reload schema';
