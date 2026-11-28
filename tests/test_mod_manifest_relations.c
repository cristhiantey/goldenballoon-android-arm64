#include "mod_manifest.h"
#include <assert.h>
#include <string.h>

int main(void) {
    static const char valid[] =
        "[pack]\n"
        "name = Example Dependent\n"
        "author = Test\n"
        "version = 1.2.3\n"
        "priority = 150\n"
        "enabled = 1\n"
        "requires = Core Pack, Shared Assets\n"
        "conflicts = Legacy Pack\n";
    static const char malformed[] =
        "[pack]\nname = Broken\nrequires = Core,,Shared\n";
    static const char ambiguous_name[] =
        "[pack]\nname = Bad,Name\n";
    MdkrModManifest manifest;
    char error[160];

    assert(mdkr_mod_manifest_parse(valid, sizeof(valid) - 1, &manifest,
                                   error, sizeof(error)) == 0);
    assert(strcmp(manifest.name, "Example Dependent") == 0);
    assert(strcmp(manifest.requires, "Core Pack,Shared Assets") == 0);
    assert(strcmp(manifest.conflicts, "Legacy Pack") == 0);
    assert(manifest.priority == 150 && manifest.enabled == 1);

    assert(mdkr_mod_manifest_parse(malformed, sizeof(malformed) - 1, &manifest,
                                   error, sizeof(error)) != 0);
    assert(error[0] != '\0');
    assert(mdkr_mod_manifest_parse(ambiguous_name, sizeof(ambiguous_name) - 1,
                                   &manifest, error, sizeof(error)) != 0);
    return 0;
}
