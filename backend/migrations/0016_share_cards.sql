-- The picture a chat shows beside a shared flight's link, and its one line of words. Only shares made on the web send
-- them: a chat's own server fetches a preview without the link's key, so these can't be sealed like the rest. They sit
-- in the share's own row, so they go when it does: when it is switched off, and six hours after landing.
ALTER TABLE shares ADD COLUMN card BLOB;
ALTER TABLE shares ADD COLUMN card_title TEXT;
