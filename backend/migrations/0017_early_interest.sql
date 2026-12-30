-- Two answers people may give on the early access page: would they use the app ('yes', 'maybe', 'curious'), and would they
-- chip in for it ('once', 'monthly'). Null means not asked or not answered. Nobody pays anything: both are answers, not
-- payments. Additive only. Apply it before deploying the server that uses it; the server before it keeps working.
-- (0016 is another change's file; neither depends on the other.)
ALTER TABLE early_access ADD COLUMN would_use TEXT;
ALTER TABLE early_access ADD COLUMN chip_in TEXT;
