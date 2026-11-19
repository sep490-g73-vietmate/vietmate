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
        """Returns (places, method). The order is shuffled like in the training data."""
        if self.url and self.api_key:
            try:
                vector = embed_query(query)
                sights = self._search(vector, province, False, k)
                foods = self._search(vector, province, True, restaurants)
                if len(foods) < restaurants:   # restaurants not indexed yet: take them from the source data
                    others = [p for p in self.places if p["province"] == province
                              and p["place_type"] == "RESTAURANT" and p not in foods]
                    random.Random(seed).shuffle(others)
                    foods += others[:restaurants - len(foods)]
                if sights:
                    picked = (sights[:k - len(foods)] + foods)[:k]
                    random.Random(seed).shuffle(picked)
                    return picked, "qdrant"
            except Exception as e:   # network, quota, missing collection: fall back to keywords
                print(f"  qdrant retrieval failed: {e!r}", flush=True)
        return keyword_retrieve(self.places, province, query.split(","), k=k, restaurants=restaurants, seed=seed), "keyword"
