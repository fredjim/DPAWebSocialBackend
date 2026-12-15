-- La entidad Article.text ahora tiene length = 15000 (antes 5000).
-- Ampliar la columna real en BD para que coincida.
ALTER TABLE public.article
    ALTER COLUMN text TYPE character varying(15000);