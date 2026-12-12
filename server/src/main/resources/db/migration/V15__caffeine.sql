-- Caffeine, mg per 100 g, in foods.nutrients under caffeine_mg (see Nutrients.CAFFEINE).
-- Values: EFSA 2015 caffeine opinion and USDA FoodData Central averages.
UPDATE foods SET nutrients = nutrients || jsonb_build_object('caffeine_mg', v.mg)
FROM (VALUES ('base-135', 20), ('base-136', 80), ('base-137', 15), ('base-165', 10), ('base-167', 20),
             ('base-168', 30)) AS v(ref, mg)
WHERE foods.source = 'BASE' AND foods.source_ref = v.ref;

INSERT INTO foods (source, source_ref, name, kcal, protein, fat, carbs, sugar, fiber, salt, nutrients) VALUES
    ('BASE', 'base-172', 'Кофе эспрессо', 9, 0.1, 0.2, 1.7, 0, 0, 0, '{"caffeine_mg": 212}'),
    ('BASE', 'base-173', 'Кофе чёрный (фильтр, американо)', 2, 0.1, 0, 0, 0, 0, 0, '{"caffeine_mg": 40}'),
    ('BASE', 'base-174', 'Капучино', 41, 2.2, 1.9, 3.4, 3.4, 0, 0.1, '{"caffeine_mg": 35}'),
    ('BASE', 'base-175', 'Латте', 48, 2.8, 2.1, 4.3, 4.3, 0, 0.1, '{"caffeine_mg": 25}'),
    ('BASE', 'base-176', 'Кофе растворимый (напиток)', 2, 0.1, 0, 0.3, 0, 0, 0, '{"caffeine_mg": 30}'),
    ('BASE', 'base-177', 'Чай чёрный без сахара', 1, 0, 0, 0.3, 0, 0, 0, '{"caffeine_mg": 20}'),
    ('BASE', 'base-178', 'Чай зелёный без сахара', 1, 0.2, 0, 0, 0, 0, 0, '{"caffeine_mg": 12}'),
    ('BASE', 'base-179', 'Энергетический напиток', 45, 0, 0, 11, 11, 0, 0.2, '{"caffeine_mg": 32}'),
    ('BASE', 'base-180', 'Какао на молоке', 77, 3.4, 3.1, 9, 8, 0.7, 0.1, '{"caffeine_mg": 3}'),
    ('BASE', 'base-181', 'Кофе без кофеина', 2, 0.1, 0, 0, 0, 0, 0, '{"caffeine_mg": 1}')
ON CONFLICT (source, source_ref) DO NOTHING;

-- Foods kept from AI estimates and by hand before caffeine was counted: plain coffee and tea drinks by name.
UPDATE foods SET nutrients = nutrients || jsonb_build_object('caffeine_mg', CASE
        WHEN lower(name) ~ 'без кофеина|decaf' THEN 1
        WHEN lower(name) ~ '^(кофе )?(эспрессо|ристретто|espresso|doppio|допио)' THEN 212
        WHEN lower(name) ~ '^(кофе )?(капучино|флэт уайт|флет уайт|cappuccino|flat white)' THEN 35
        WHEN lower(name) ~ '^(кофе )?(латте|раф|latte)' THEN 25
        WHEN lower(name) ~ '^(кофе )?(американо|americano)' THEN 40
        WHEN lower(name) ~ '^кофе' THEN 35
        WHEN lower(name) ~ '^чай (зел|бел|улун)' THEN 12
        WHEN lower(name) ~ '^чай (травян|ромаш|мят|фрукт|ройбуш|из шиповника|липов)' THEN 0
        WHEN lower(name) ~ '^чай( |$)' THEN 20
    END)
WHERE source IN ('AI', 'USER') AND NOT nutrients ? 'caffeine_mg'
  AND lower(name) ~ '^(кофе|эспрессо|ристретто|espresso|doppio|допио|капучино|флэт уайт|флет уайт|cappuccino|flat white|латте|раф|latte|американо|americano|чай( |$))';
UPDATE foods SET nutrients = nutrients - 'caffeine_mg' WHERE (nutrients ->> 'caffeine_mg')::numeric = 0;

-- Items logged with those foods get it too, for their grams (the item keeps its snapshot otherwise).
UPDATE meal_items i SET nutrients = i.nutrients || jsonb_build_object('caffeine_mg',
        round((f.nutrients ->> 'caffeine_mg')::numeric * i.grams / 100, 3))
FROM foods f
WHERE i.food_id = f.id AND f.nutrients ? 'caffeine_mg' AND NOT i.nutrients ? 'caffeine_mg';
