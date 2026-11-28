#include "../game/src/online/online_race_boot.c"
#include <assert.h>
s32 gGameMode,gGameCurrentEntrance,gGameCurrentCutscene;
static int stage;
uint8_t mdkr_net_roster_runtime_canonical_player_count(uint8_t fallback){(void)fallback;return 2;}
void set_rng_seed(s32 seed){assert(stage++==0);assert(seed==3);}
void menu_online_versus_race_setup(s32 track,s32 players){assert(stage++==1);assert(track==7&&players==2);}
void init_racer_headers(void){assert(stage++==2);}
Vehicle get_level_default_vehicle(void){return VEHICLE_CAR;}
void load_next_ingame_level(s32 players,s32 track,Vehicle vehicle){assert(stage++==3);assert(players==2&&track==-1&&vehicle==VEHICLE_CAR);assert(gGameMode==GAMEMODE_INGAME);}
void transition_end(void){assert(stage++==4);}
void enable_new_screen_transitions(void){assert(stage++==5);}
s32 transition_begin(FadeTransition *t){assert(stage++==6);assert(t->type==(FADE_FULLSCREEN|FADE_FLAG_OUT));assert(t->endTimer==0&&t->duration==20);return 1;}
int main(void){MdkrMatchLaunchDescriptorV1 launch={0};launch.manifest.track_id=7;launch.manifest.rng_seed=UINT64_C(0x100000002);mdkr_online_boot_direct_race(&launch);assert(stage==7);puts("PASS: online loads level before replacing FADE_STAY with a finite reveal.");return 0;}
