-- Los artículos creados hasta ahora quedaron con date = NULL porque el cliente enviaba ''.
-- Se rellena con la fecha de creación para que todos tengan fecha.
UPDATE public.article SET date = created_date WHERE date IS NULL;
