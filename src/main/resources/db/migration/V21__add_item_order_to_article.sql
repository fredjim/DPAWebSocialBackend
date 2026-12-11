-- V21__add_item_order_to_article.sql
-- Agrega item_order a article (orden dentro de cada section) y el permiso REORDER_ARTICLE.

-- 1. Columna nullable para poder rellenar los registros existentes
ALTER TABLE public.article
    ADD COLUMN IF NOT EXISTS item_order integer;

-- 2. Backfill: numerar los artículos existentes dentro de cada section, preservando el
--    orden visible actual (created_date ASC, nulls al final). Los artículos sin section_id
--    forman su propio grupo.
WITH ordered AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY section_id
               ORDER BY created_date ASC NULLS LAST, id ASC
           ) AS rn
    FROM public.article
)
UPDATE public.article a
SET item_order = ordered.rn
FROM ordered
WHERE a.id = ordered.id;

-- 3. Ahora sí, NOT NULL
ALTER TABLE public.article
    ALTER COLUMN item_order SET NOT NULL;

-- 4. Índice para las consultas ordenadas por section (sin unique, igual que section)
CREATE INDEX IF NOT EXISTS idx_article_section_item_order
    ON public.article (section_id, item_order);

-- 5. Permiso para reordenar artículos: solo ROOT y ADMIN
INSERT INTO public.permissions (id_permission, name_permission) VALUES
    (50, 'REORDER_ARTICLE')
ON CONFLICT DO NOTHING;

UPDATE public.permissions
SET is_system_only = TRUE
WHERE name_permission = 'REORDER_ARTICLE';

SELECT setval(pg_get_serial_sequence('public.permissions', 'id_permission'),
              (SELECT MAX(id_permission) FROM public.permissions));

INSERT INTO public.rol_permissions (role_id, permission_id) VALUES
    (1, 50),   -- ROOT  → REORDER_ARTICLE
    (2, 50)    -- ADMIN → REORDER_ARTICLE
ON CONFLICT DO NOTHING;
