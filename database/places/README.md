# Place database (source = PLACE_DB)

Places scraped from csdl.vietnamtourism.gov.vn on 28/10/2026:

| Section | Page | Rows | place_type |
|---|---|---|---|
| dest | /dest (điểm đến) | 1.064 | MUSEUM, PARK, RELIGIOUS_SITE, HISTORIC_SITE, BEACH, NATURE, SPORTS, CULTURE, ATTRACTION (no type on the site) |
| area | /area (khu du lịch) | 26 | TOURIST_AREA |
| rest | /rest (nhà hàng) | 2.625 | RESTAURANT |

- The rows are loaded by `database/seed.sql` (last section, after the 12 sample places), so running
  `vietmate.sql` then `seed.sql` is enough. `google_place_id` is `VNT-<SECTION>-<item id>` until the place
  is matched to a Google place. Latitude / longitude are NULL (the site has no coordinates).
- `places_import.json`: the same rows with everything the site shows (full content, images, phone, email,
  website, opening hours of restaurants, source URL). Used by `experiments/place-search`.
- `province` uses the 34 provinces after the 2025 merger, short names ("Hồ Chí Minh", "Đà Nẵng", "Huế").
  Places listed under an old province are mapped from their address (e.g. Vũng Tàu → Hồ Chí Minh).

Scrape again (Python 3 standard library only, ~0.8 s per page; `cache/` makes a rerun resumable):

```bash
python3 scraper/scrape_section.py dest out_dest
python3 scraper/scrape_section.py area out_area
python3 scraper/scrape_section.py rest out_rest
python3 scraper/build_import.py out_places.sql dest=out_dest/places.json area=out_area/places.json rest=out_rest/places.json
```

`build_import.py` writes `out_places.sql` and `out_places.json`. Replace the `INSERT INTO places` lines of the
last section of `seed.sql` with the ones in `out_places.sql`, and copy `out_places.json` over `places_import.json`.
