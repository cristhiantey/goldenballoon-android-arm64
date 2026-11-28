#include "mod_registry.h"

#include <assert.h>
#include <stdio.h>
#include <string.h>

static void add_pack(MdkrModRegistry *reg, const char *name,
                     const char *requires, const char *conflicts, int enabled) {
    MdkrModEntry *entry;
    assert(reg->count < MDKR_MOD_MAX_PACKS);
    entry = &reg->entries[reg->count++];
    memset(entry, 0, sizeof(*entry));
    snprintf(entry->manifest.name, sizeof(entry->manifest.name), "%s", name);
    snprintf(entry->manifest.requires, sizeof(entry->manifest.requires), "%s", requires ? requires : "");
    snprintf(entry->manifest.conflicts, sizeof(entry->manifest.conflicts), "%s", conflicts ? conflicts : "");
    entry->manifest.enabled = enabled;
}

static void reset(MdkrModRegistry *reg) { memset(reg, 0, sizeof(*reg)); }

int main(void) {
    MdkrModRegistry reg;

    reset(&reg);
    add_pack(&reg, "Core", NULL, NULL, 1);
    add_pack(&reg, "Visual Layer", "Core", NULL, 1);
    assert(mdkr_mod_registry_validate_relations(&reg) == 0);
    assert(reg.entries[0].manifest.enabled && reg.entries[1].manifest.enabled);

    reset(&reg);
    add_pack(&reg, "Dependent", "Missing Pack", NULL, 1);
    assert(mdkr_mod_registry_validate_relations(&reg) == 1);
    assert(!reg.entries[0].manifest.enabled);
    assert(strstr(reg.entries[0].disable_reason, "requires missing") != NULL);

    reset(&reg);
    add_pack(&reg, "A", "B", NULL, 1);
    add_pack(&reg, "B", "Missing", NULL, 1);
    assert(mdkr_mod_registry_validate_relations(&reg) == 2);
    assert(!reg.entries[0].manifest.enabled && !reg.entries[1].manifest.enabled);

    reset(&reg);
    add_pack(&reg, "New Assets", NULL, "Legacy Assets", 1);
    add_pack(&reg, "Legacy Assets", NULL, NULL, 1);
    assert(mdkr_mod_registry_validate_relations(&reg) == 2);
    assert(!reg.entries[0].manifest.enabled && !reg.entries[1].manifest.enabled);
    assert(strstr(reg.entries[0].disable_reason, "conflicts with pack") != NULL);
    assert(strstr(reg.entries[1].disable_reason, "conflicts with pack") != NULL);

    reset(&reg);
    add_pack(&reg, "Same Identity", NULL, NULL, 1);
    add_pack(&reg, "same identity", NULL, NULL, 1);
    assert(mdkr_mod_registry_validate_relations(&reg) == 2);
    assert(!reg.entries[0].manifest.enabled && !reg.entries[1].manifest.enabled);

    reset(&reg);
    add_pack(&reg, "Base", NULL, NULL, 0);
    add_pack(&reg, "Dependent", "Base", NULL, 1);
    assert(mdkr_mod_registry_validate_relations(&reg) == 2);
    assert(!reg.entries[0].manifest.enabled && !reg.entries[1].manifest.enabled);

    puts("PASS: native mod registry dependencies, conflicts, duplicate identities and fail-closed behavior");
    return 0;
}
