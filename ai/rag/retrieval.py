"""RAG step: about 20 candidate places for a request – sights ranked by meaning (Gemini embedding + Qdrant,
the collection the app's PlaceEmbeddingService builds) plus restaurants for the meals.

Hits are matched back to places_import.json by the google_place_id payload (index_places.py) or, for points
indexed by the app (no google_place_id), by name + province + address. If Qdrant or the embedding API is not reachable, the
keyword ranking of common.retrieve is used instead (the answer says which one ran).
"""
import os, random, sys
_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import load_places, retrieve as keyword_retrieve
from gemini import embed_query, post_json, setting

COLLECTION = "vietmate_places"

# Maps popular sub-regions / cities / pre-2025 province names to (merged_province_in_db, optional_sub_keywords)
DEST_ALIASES = {
    "hà giang": ("Tuyên Quang", ("hà giang", "đồng văn", "quản bạ", "mèo vạc", "yên minh", "vị xuyên", "hoàng su phì", "lũng cú", "mã pì lèng")),
    "đồng văn": ("Tuyên Quang", ("đồng văn", "lũng cú", "mã pì lèng", "mèo vạc", "hà giang")),
    "đà lạt": ("Lâm Đồng", ("đà lạt", "lạc dương", "đức trọng", "lâm hà", "xuân hương", "tuyền lâm")),
    "mũi né": ("Lâm Đồng", ("mũi né", "phan thiết", "bình thuận", "hàm tiến")),
    "phan thiết": ("Lâm Đồng", ("phan thiết", "mũi né", "bình thuận")),
    "bình thuận": ("Lâm Đồng", ("bình thuận", "phan thiết", "mũi né", "phú quý")),
    "hội an": ("Đà Nẵng", ("hội an", "cẩm châu", "cẩm thanh", "cẩm nam", "cù lao chàm", "quảng nam")),
    "quảng nam": ("Đà Nẵng", ("hội an", "mỹ sơn", "tam kỳ", "quảng nam")),
    "sa pa": ("Lào Cai", ("sa pa", "sapa", "fansipan", "bản cát cát", "ô quy hồ")),
    "sapa": ("Lào Cai", ("sa pa", "sapa", "fansipan", "bản cát cát", "ô quy hồ")),
    "nha trang": ("Khánh Hòa", ("nha trang", "vĩnh nguyên", "hòn tre", "cam ranh")),
    "phú quốc": ("An Giang", ("phú quốc", "an thới", "dương đông", "hàm ninh", "gành dầu", "hòn thơm")),
    "kiên giang": ("An Giang", ("phú quốc", "rạch giá", "hà tiên", "kiên giang")),
    "quy nhơn": ("Gia Lai", ("quy nhơn", "qui nhơn", "kỳ co", "eo gió", "nhơn lý", "bình định")),
    "bình định": ("Gia Lai", ("quy nhơn", "qui nhơn", "tây sơn", "tuy phước", "phù cát", "bình định")),
    "vũng tàu": ("Hồ Chí Minh", ("vũng tàu", "bà rịa", "côn đảo", "hồ tràm")),
    "bà rịa": ("Hồ Chí Minh", ("vũng tàu", "bà rịa", "côn đảo", "hồ tràm")),
    "sài gòn": ("Hồ Chí Minh", ()),
    "hạ long": ("Quảng Ninh", ("hạ long", "bãi cháy", "tuần châu", "hòn gai")),
    "phú yên": ("Đắk Lắk", ("tuy hòa", "phú yên", "gành đá đĩa", "bãi xép")),
    "tuy hòa": ("Đắk Lắk", ("tuy hòa", "phú yên", "gành đá đĩa")),
    "quảng bình": ("Quảng Trị", ("phong nha", "đồng hới", "quảng bình", "bố trạch")),
    "phong nha": ("Quảng Trị", ("phong nha", "bố trạch", "quảng bình")),
    "mộc châu": ("Sơn La", ("mộc châu", "vân hồ")),
    "tam đảo": ("Phú Thọ", ("tam đảo", "vĩnh phúc")),
    "hòa bình": ("Phú Thọ", ("hòa bình", "hoà bình", "mai châu")),
    "mai châu": ("Phú Thọ", ("mai châu", "hòa bình", "hoà bình")),
}


def resolve_province_and_pool(places, province_or_dest):
    raw = (province_or_dest or "").strip()
    low = raw.lower()
    direct = [p for p in places if p.get("province") == raw]
    if direct:
        return raw, direct
    alias = DEST_ALIASES.get(low)
    if not alias:
        for k, v in DEST_ALIASES.items():
            if k in low:
                alias = v
                break
    if alias:
        db_prov, sub_kws = alias
        prov_pool = [p for p in places if p.get("province") == db_prov]
        if sub_kws:
            sub_pool = [
                p for p in prov_pool
                if any(kw in ((p.get("address") or "") + " " + (p.get("name") or "")).lower() for kw in sub_kws)
            ]
            if len(sub_pool) >= 4:
                return db_prov, sub_pool
        return db_prov, prov_pool
    # Fallback substring match on address/province
    sub = [p for p in places if low and (low in (p.get("province") or "").lower() or low in (p.get("address") or "").lower())]
    return raw, sub


def _key(name, province, address):
    return (name or "").strip().lower(), province or "", (address or "").strip().lower()


class Retriever:
    def __init__(self, places=None):
        self.places = places or load_places()
        self.by_key = {_key(p["name"], p["province"], p.get("address")): p for p in self.places}
        self.by_id = {p["google_place_id"]: p for p in self.places}
        self.by_name = {}
        for p in self.places:
            self.by_name.setdefault(((p["name"] or "").strip().lower(), p["province"]), p)
        self.url, self.api_key = (setting("QDRANT_URL") or "").rstrip("/"), setting("QDRANT_API_KEY")

    def _search(self, vector, province, restaurants, limit):
        in_province = {"key": "province", "match": {"value": province}}
        restaurant = {"key": "place_type", "match": {"value": "RESTAURANT"}}
        flt = {"must": [in_province, restaurant]} if restaurants else {"must": [in_province], "must_not": [restaurant]}
        res = post_json(f"{self.url}/collections/{COLLECTION}/points/search",
                        {"vector": vector, "limit": limit, "filter": flt, "with_payload": True},
                        {"api-key": self.api_key}, timeout=20)
        out = []
        for hit in res["result"]:
            pl = hit["payload"]
            p = self.by_id.get(pl.get("google_place_id")) \
                or self.by_key.get(_key(pl.get("name"), pl.get("province"), pl.get("address"))) \
                or self.by_name.get(((pl.get("name") or "").strip().lower(), pl.get("province")))
            if p and p not in out:
                out.append(p)
        return out

    def candidates(self, province, query, k=20, restaurants=6, seed=0):
        """Returns (places, method). Supports city/sub-region aliases (e.g. Hà Giang -> Tuyên Quang)."""
        db_prov, sub_pool = resolve_province_and_pool(self.places, province)
        is_subregion = (db_prov != province and len(sub_pool) > 0 and len(sub_pool) < len([p for p in self.places if p.get("province") == db_prov]))
        if not is_subregion and self.url and self.api_key:
            try:
                vector = embed_query(query)
                sights = self._search(vector, db_prov, False, k)
                foods = self._search(vector, db_prov, True, restaurants)
                if len(foods) < restaurants:   # restaurants not indexed yet: take them from the source data
                    others = [p for p in self.places if p["province"] == db_prov
                              and p["place_type"] == "RESTAURANT" and p not in foods]
                    random.Random(seed).shuffle(others)
                    foods += others[:restaurants - len(foods)]
                if sights:
                    picked = (sights[:k - len(foods)] + foods)[:k]
                    random.Random(seed).shuffle(picked)
                    return picked, "qdrant"
            except Exception as e:   # network, quota, missing collection: fall back to keywords
                print(f"  qdrant retrieval failed: {e!r}", flush=True)
        if sub_pool:
            # Normalize temporary province copy so keyword_retrieve filters cleanly on sub_pool
            tagged = [{**p, "province": province} for p in sub_pool]
            return keyword_retrieve(tagged, province, query.split(","), k=k, restaurants=restaurants, seed=seed), "keyword_subregion"
        return keyword_retrieve(self.places, db_prov, query.split(","), k=k, restaurants=restaurants, seed=seed), "keyword"
