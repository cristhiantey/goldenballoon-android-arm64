#!/usr/bin/env python3
"""Source-contract regressions for the PATCH32 US v1.0 model-cache repair.

These checks intentionally do not compile or execute the Android/native engine.
They guard the exact source invariants that were previously missing from v77.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
SOURCE = (ROOT / "game/src/object_models.c").read_text(encoding="utf-8")


def function_body(source: str, signature: str, next_signature: str) -> str:
    start = source.index(signature)
    end = source.index(next_signature, start)
    return source[start:end]


INIT = function_body(
    SOURCE,
    "ModelInstance *object_model_init(s32 modelID, s32 flags)",
    "static void *model_instance_allocate(s32 size)",
)
INSTANCE = function_body(
    SOURCE,
    "ModelInstance *model_instance_init(ObjectModel *model, s32 flags)",
    "void free_3d_model(ModelInstance *modInst)",
)
FREE = function_body(
    SOURCE,
    "void free_3d_model(ModelInstance *modInst)",
    "void free_model_data(ObjectModel *mdl)",
)
ROLLBACK = function_body(
    SOURCE,
    "static void object_model_cache_rollback(",
    "void allocate_object_model_pools(void)",
)


class Patch32V77ModelCacheTests(unittest.TestCase):
    def test_new_slot_is_reserved_for_both_v77_and_v80(self):
        reservation = INIT.split("cacheIndex = gModelCacheCount;", 1)[1].split(
            "temp_s0 = gObjectModelTable[modelID];", 1
        )[0]
        self.assertIn("gModelCacheCount++;", reservation)
        self.assertNotRegex(reservation, r"#\s*if\s+VERSION")

    def test_failed_fresh_allocation_restores_high_water_count(self):
        alloc_failure = INIT.split("objMdl = (ObjectModel *) mempool_alloc(modelSize, COLOUR_TAG_RED);", 1)[1].split("#ifdef NATIVE_PORT", 1)[0]
        self.assertIn("object_model_cache_rollback(cacheIndex, cacheChanged, cacheSlotReused);", alloc_failure)
        self.assertIn("gModelCacheCount--;", ROLLBACK)

    def test_all_late_failure_paths_restore_reused_or_fresh_reservation(self):
        cleanup = INIT.split("block_30:", 1)[1]
        self.assertIn("object_model_cache_rollback(cacheIndex, cacheChanged, cacheSlotReused);", cleanup)
        self.assertIn("gModelCacheCount--;", ROLLBACK)
        self.assertIn("D_8011D628[D_8011D634++] = cacheIndex;", ROLLBACK)
        self.assertNotRegex(ROLLBACK, r"#\s*if\s+VERSION")

    def test_reservation_is_marked_empty_before_nested_resource_loads(self):
        clear_entry = INIT.index("gModelCache[ASSETCACHE_ID(cacheIndex)] = -1;")
        first_resource = INIT.index("temp_s0 = gObjectModelTable[modelID];")
        self.assertLess(clear_entry, first_resource)
        self.assertIn("gModelCache[ASSETCACHE_PTR(cacheIndex)] = -1;", INIT)

    def test_cache_counters_and_storage_are_validated_before_scan(self):
        validation = INIT.split("// Check if the model already exists in the cache.", 1)[0]
        self.assertIn("gModelCacheCount > MODEL_LOADED_MAX", validation)
        self.assertIn("D_8011D634 > MODEL_CACHE_FREE_MAX", validation)
        self.assertIn("gModelCache == NULL", validation)
        self.assertIn("D_8011D628 == NULL", validation)

    def test_invalid_recycled_slot_is_returned_to_free_list(self):
        recycled = INIT.split("cacheIndex = D_8011D628[D_8011D634];", 1)[1].split(
            "} else {", 1
        )[0]
        self.assertIn("cacheIndex < 0 || cacheIndex >= MODEL_LOADED_MAX", recycled)
        self.assertIn("D_8011D634++;", recycled)

    def test_null_model_returns_before_first_dereference(self):
        guard = INSTANCE.split("if (model == NULL)", 1)[1].split(
            "if (model->numberOfAnimations", 1
        )[0]
        self.assertIn("return NULL;", guard)

    def test_cache_hit_rejects_empty_or_null_model_pointer(self):
        scan = INIT.split("// Check if the model already exists in the cache.", 1)[1].split(
            "cacheSlotReused = FALSE;", 1
        )[0]
        self.assertIn("gModelCache[ASSETCACHE_PTR(i)] == -1", scan)
        self.assertIn("gModelCache[ASSETCACHE_PTR(i)] == 0", scan)
        self.assertIn("if (objMdl == NULL)", scan)
        self.assertIn("continue;", scan)

    def test_free_model_instance_rejects_null_model_pointer(self):
        model_guard = FREE.split("model = modInst->objModel;", 1)[1].split(
            "#ifdef NATIVE_PORT", 1
        )[0]
        self.assertIn("if (model == NULL)", model_guard)
        self.assertIn("mempool_free(modInst);", model_guard)
        self.assertIn("return;", model_guard)

    def test_free_slot_overflow_does_not_leave_a_dangling_cache_pointer(self):
        guard = FREE.split("if (modelIndex != -1)", 1)[1].split(
            "free_model_data(model);", 1
        )[0]
        self.assertIn("D_8011D634 >= MODEL_CACHE_FREE_MAX", guard)
        self.assertIn("model->references = 1;", guard)
        self.assertIn("mempool_free(modInst);", guard)


    def test_model_compressed_range_is_checked_before_read_or_allocation(self):
        range_check = INIT.split("modelAssetSectionSize = asset_table_size(ASSET_OBJECT_MODELS);", 1)[1].split(
            "objMdl = (ObjectModel *) mempool_alloc", 1
        )[0]
        self.assertIn("modelSpan < 8", range_check)
        self.assertIn("temp_s0 > modelAssetSectionSize - (s32)modelSpan", range_check)
        self.assertIn("modelUncompressedSize <= 0", range_check)
        self.assertIn("sp48 > modelSize", range_check)

    def test_gzip_header_read_failure_returns_zero_instead_of_stale_size(self):
        gzip = (ROOT / "game/src/gzip.c").read_text(encoding="utf-8")
        body = function_body(gzip, "s32 gzip_size_uncompressed(", "u8 *gzip_inflate(")
        self.assertIn("asset_load(assetIndex, (uintptr_t)gPackedHeader, assetOffset, 8) != 8", body)
        self.assertIn("return 0;", body)

    def test_model_payload_dma_and_decompression_are_checked_before_normalization(self):
        payload = INIT.split("compressedData = (u8 *)objMdl + modelSize - sp48;", 1)[1].split(
            "objMdl->textures =", 1
        )[0]
        self.assertIn("asset_load(ASSET_OBJECT_MODELS", payload)
        self.assertIn("!= sp48", payload)
        self.assertIn("gzip_inflate_output != (u8 *)objMdl + modelUncompressedSize", payload)

    def test_animation_table_ranges_and_partial_loads_are_bounded(self):
        anim = function_body(
            SOURCE,
            "s32 model_anim_init(ObjectModel *model, s32 modelID)",
            "void func_80061C0C(Object *obj)",
        )
        self.assertIn("end >= animationOffsetCount", anim)
        self.assertIn("animationSpan < 8", anim)
        self.assertIn("assetSize > size", anim)
        self.assertIn("asset_load(ASSET_OBJECT_ANIMATIONS", anim)
        self.assertIn("!= assetSize", anim)
        self.assertIn("goto animation_load_failed;", anim)
        self.assertIn("mempool_free(DKR_PTR(void, model->animations));", anim)
        self.assertIn("gzip_inflate_output !=", anim)

    def test_rollback_preserves_a_newer_nested_successful_slot(self):
        self.assertIn("cacheIndex == gModelCacheCount - 1", ROLLBACK)
        self.assertIn("D_8011D628[D_8011D634++] = cacheIndex;", ROLLBACK)
        self.assertIn("nested successful load may have reserved a newer slot", ROLLBACK)

    def test_model_and_animation_index_tables_are_bounded_during_pool_setup(self):
        pools = function_body(
            SOURCE,
            "void allocate_object_model_pools(void)",
            "ModelInstance *object_model_init(s32 modelID, s32 flags)",
        )
        self.assertIn("asset_table_size(ASSET_OBJECT_MODELS_TABLE)", pools)
        self.assertIn("gNumModelIDs < modelTableEntries", pools)
        self.assertIn("has no terminator", pools)
        self.assertIn("animationIdTableBytes < (gNumModelIDs + 1)", pools)
        self.assertIn("animationOffsetTableBytes % (s32)sizeof(s32)", pools)

    def test_gzip_header_storage_is_checked_before_dma(self):
        gzip = (ROOT / "game/src/gzip.c").read_text(encoding="utf-8")
        body = function_body(gzip, "s32 gzip_size_uncompressed(", "u8 *gzip_inflate(")
        self.assertIn("gPackedHeader == NULL", body)
        self.assertLess(body.index("gPackedHeader == NULL"), body.index("asset_load("))

    def test_both_engine_profiles_and_package_identity_are_preserved(self):
        cmake = (ROOT / "CMakeLists.txt").read_text(encoding="utf-8")
        self.assertIn("VERSION_us_v77", cmake)
        self.assertIn("VERSION_us_v80", cmake)
        package = (ROOT / "tools/android/package_sdk.py").read_text(encoding="utf-8")
        self.assertIn("root.set('package','org.goldenballoon.mobile')", package)
        build = (ROOT / "tools/android/build_v47.sh").read_text(encoding="utf-8")
        self.assertIn("40736", build)
        self.assertIn("GB_SIGNING_KEYSTORE", build)


if __name__ == "__main__":
    unittest.main(verbosity=2)
