#include "vehicle_misc.h"

#include "audio.h"
#include "camera.h"
#include "macros.h"
#include "objects.h"
#include "particles.h"
#include "racer.h"
#include "types.h"
#include <math.h>

/************ .data ************/

// The highest index that ever seems to be read from this table is 6.
u16 gRocketVoiceTable[16] = {
    SOUND_VOICE_BOSS_LAUGH2,
    SOUND_VOICE_TRICKY_HM,
    SOUND_VOICE_TRICKY_HMMM,
    SOUND_VOICE_WIZPIG_LAUGH4,
    SOUND_VOICE_WIZPIG_LAUGH2,
    SOUND_VOICE_WIZPIG_GROAN,
    SOUND_VOICE_WIZPIG_LAUGH3,
    SOUND_VOICE_SMOKEY_HAH, // Never read from this point?
    SOUND_VOICE_SMOKEY_LAUGH,
    SOUND_VOICE_SMOKEY_HM,
    SOUND_VOICE_SMOKEY_HM2,
    SOUND_VOICE_CONKER_YEHAHA,
    SOUND_VOICE_TIMBER_WOW,
    SOUND_WHOOSH2,
    SOUND_NONE,
    SOUND_NONE,
};

/*******************************/

/************ .bss ************/

s8 gRocketCutsceneTimer;
s8 gRocketStartBoost;
extern s8 gRacerWaveType;
extern s32 gCurrentStickX;


/******************************/

/* Track-agnostic phase wrapper: reuse the retail rocket's flight solver on a
 * local Wizpig form, but avoid the rematch-only animation/cutscene routine. */
void update_rocket_form(s32 updateRate, f32 updateRateF, Object *obj,
                        Object_Racer *racer, u32 *input,
                        u32 *buttonsPressed, s32 *startTimer) {
    s16 savedHeadAngle;
    s32 savedStickX;
    if (obj == NULL || racer == NULL || obj->header == NULL ||
        obj->interactObj == NULL || obj->modelInstances == NULL) {
        /* Selection/track transitions can briefly expose a racer before the
         * race object is fully composed. Do not enter the retail flight solver
         * with incomplete collision/model state. */
        return;
    }
    savedHeadAngle = racer->headAngle;
    s16 savedAnimation = obj->animationID;
    s16 savedFrame = obj->animFrame;
    f32 savedAnimationSpeed = racer->animationSpeed;
    /* Surface state is recomputed by racer.c for the rocket form on every
     * frame. Do not infer water from vehicleID/vehicleIDPrev: those IDs are the
     * effective result from the previous tick and used to stick the rocket in
     * hovercraft mode after leaving a water segment. */
    s32 onWaterTrack = (racer->waterTimer > 0 ||
                        gRacerWaveType == SURFACE_WATER_CALM ||
                        gRacerWaveType == SURFACE_WATER_WAVY ||
                        gRacerWaveType == SURFACE_WATER_UNK_F);
    (void)buttonsPressed;
    set_boss_voice_clip_offset(gRocketVoiceTable);
    /* R1's native double-tap flag must reach the retail flight solver so the
     * rocket can perform the same stunt as the boss. Keep water tracks on the
     * stock hovercraft solver; on regular tracks use the native flight solver.
     * Do not clear zipperDirCorrection here: the zipper object loop sets this
     * hand-off flag for airborne racers, and both native plane/hovercraft
     * solvers consume it to align the racer and apply the boost. Clearing it
     * every tick made the custom rocket pass through air/water zippers. */
    if (onWaterTrack) {
        racer->vehicleID = VEHICLE_HOVERCRAFT;
        racer->vehicleIDPrev = VEHICLE_HOVERCRAFT;
        func_80046524(updateRate, updateRateF, obj, racer);
    } else {
        /* The retail flight solver reads the global analog X value and ramps
         * steering too gently for this custom rocket form. Increase only its
         * horizontal input by 15%, bounded to the normal controller range,
         * then restore the input for menus/HUD and later racers in the frame. */
        s32 flightStickX;
        savedStickX = gCurrentStickX;
        flightStickX = (savedStickX * 115) / 100;
        if (flightStickX < -75) flightStickX = -75;
        if (flightStickX > 75) flightStickX = 75;
        gCurrentStickX = flightStickX;
        racer->vehicleID = VEHICLE_CARPET;
        racer->vehicleIDPrev = VEHICLE_ROCKET;
        func_80049794(updateRate, updateRateF, obj, racer);
        gCurrentStickX = savedStickX;
        /* L is the rocket's dedicated lift/launch control. Keep it out of the
         * shared flight solver and apply a small, bounded vertical impulse only
         * on land/air tracks; water continues to use the stock hovercraft path. */
        if (input != NULL && (*input & L_TRIG) != 0u) {
            const f32 liftStep = 0.16f * updateRateF;
            if (obj->y_velocity < 3.8f) {
                obj->y_velocity += liftStep;
                if (obj->y_velocity > 3.8f) obj->y_velocity = 3.8f;
            }
        }
    }
    /* Publish the effective native vehicle after physics, not the donor car.
     * This is what lets item, water, pad, and broadphase collision code see a
     * plane in flight or a hovercraft over water on the rest of this tick. */
    racer->vehicleIDPrev = onWaterTrack ? VEHICLE_HOVERCRAFT : VEHICLE_PLANE;
    racer->vehicleID = onWaterTrack ? VEHICLE_HOVERCRAFT : VEHICLE_PLANE;
    racer->headAngle = savedHeadAngle;
    racer->animationSpeed = savedAnimationSpeed;
    obj->animationID = savedAnimation;
    obj->animFrame = savedFrame;
    obj->particleEmittersEnabled = OBJ_EMIT_NONE;
    update_vehicle_particles(obj, updateRate);
    /* This wrapper represents the player's controllable Wizpig rocket form.
     * The stock proximity fade compares against player one only; multiplayer
     * overtaking can therefore leave the replacement rider nearly transparent.
     * Keep this form fully visible. The boss's stock update_rocket below retains
     * the original fade behavior. */
    racer->transparency = 255;
    /* Rocket boost geometry is emitted by racerfx_update(), after it flips and
     * clears the native boost vertex/triangle buffers. Building it here runs in
     * the physics phase and leaves indexes referencing a different frame's
     * buffer when the renderer swaps buffers. */
    (void) startTimer;
}

enum RocketAnimations { ANIM_ROCKET_IDLE, ANIM_ROCKET_DAMAGE };

/**
 * Top level update function for the Wizpig Rocket vehicle, used in the Wizpig rematch.
 */
void update_rocket(s32 updateRate, f32 updateRateF, Object *obj, Object_Racer *racer, u32 *input, u32 *buttonsPressed,
                   s32 *startTimer) {
    s16 animID;
    s16 animFrame;
    s16 tempHeadAngle;
    f32 diffZ;
    f32 diffX;
    s32 tempStartTimer;
    Object *someObj;
    Object *firstRacerObj;
    Object_Boost *boost;
    ModelInstance *modInst;
    ObjectModel *objModel;

    set_boss_voice_clip_offset(gRocketVoiceTable);
    racer->tappedR = 0;
    animID = obj->animationID;
    animFrame = obj->animFrame;
    tempHeadAngle = racer->headAngle;
    if (racer->velocity < 0.3 && -0.3 < racer->velocity) {
        *buttonsPressed = 0;
    }
    if (racer->raceFinished == TRUE && func_80023568()) {
        func_80021400(130);
        racer->raceFinished++;
    }
    tempStartTimer = *startTimer;
    if (tempStartTimer == 100) {
        gRocketCutsceneTimer = 0;
    }
    racer->zipperDirCorrection = FALSE;
    if (racer->playerIndex == PLAYER_COMPUTER) {
        if (*startTimer != 100) {
            *startTimer -= 30; //!@Delta THRESHOLD: race-start boost decision countdown, unmarked instance of the same defect shape as issue #26; see vehicle_bubbler.c for the full note.
            if (*startTimer < 0) {
                if (gRocketStartBoost == FALSE) {
                    play_random_boss_sound(BOSS_SOUND_POSITIVE);
                }
                gRocketStartBoost = TRUE;
                *startTimer = 0;
                *input |= A_BUTTON;
            } else {
                gRocketStartBoost = FALSE;
            }
        }
    }
    racer->vehicleID = VEHICLE_CARPET;
    func_80049794(updateRate, updateRateF, obj, racer);
    racer->vehicleID = racer->vehicleIDPrev;
    *startTimer = tempStartTimer;
    obj->particleEmittersEnabled = OBJ_EMIT_NONE;
    racer->headAngle = tempHeadAngle;
    obj->animationID = animID;
    obj->animFrame = animFrame;
    if (racer->attackType != ATTACK_NONE && obj->animationID != ANIM_ROCKET_DAMAGE) {
        play_random_boss_sound(BOSS_SOUND_NEGATIVE);
        sound_play(SOUND_EXPLOSION, NULL);
        set_camera_shake(12.0f);
        obj->x_velocity *= 0.4;
        obj->animationID = ANIM_ROCKET_DAMAGE;
        obj->z_velocity *= 0.4;
        racer->animationSpeed = 0.0f;
        obj->y_velocity += 4.0;
    }
    racer->attackType = ATTACK_NONE;
    if (racer->approachTarget != NULL) {
        diffX = obj->x_velocity * obj->x_velocity;
        diffZ = obj->z_velocity * obj->z_velocity;
        racer->velocity = -sqrtf((diffX * diffX) + (diffZ * diffZ));
        if (racer->velocity > -0.5) {
            racer->velocity = 0.0f;
            obj->x_velocity = 0.0f;
            obj->y_velocity = 0.0f;
            obj->z_velocity = 0.0f;
        }
    }
    racer->animationSpeed += 2.0 * updateRateF;
    modInst = obj->modelInstances[0];
    objModel = modInst->objModel;
    diffX = (DKR_PTR(ObjectModel_44, objModel->animations)[obj->animationID].animLength * 16) - 17;
    while (diffX <= racer->animationSpeed) {
        racer->animationSpeed -= diffX;
        modInst->animationID = -1;
    }
    while (racer->animationSpeed <= 0.0f) {
        racer->animationSpeed += diffX;
        modInst->animationID = -1;
    }
    if (obj->animationID == ANIM_ROCKET_DAMAGE && modInst->animationID == -1) {
        obj->animationID = ANIM_ROCKET_IDLE;
        racer->animationSpeed = 0.0f;
    }
    obj->animFrame = racer->animationSpeed;
    obj->particleEmittersEnabled = OBJ_EMIT_NONE;
    update_vehicle_particles(obj, updateRate);
    fade_when_near_camera(obj, racer, 40);
    if (*startTimer != 100) {
        someObj = racerfx_get_boost(BOOST_DEFAULT);
        if (someObj != NULL) {
            boost = someObj->boost;
            someObj->properties.common.unk0 = 0;
            if (boost != NULL) {
                boost->unk72 += updateRate;
                boost->unk70 = 2;
                boost->unk74 = 1.0f;
                func_8000B750(obj, -1, 2, 1, 1);
            }
        }
    }
    firstRacerObj = get_racer_object(PLAYER_ONE);
    racer = firstRacerObj->racer;
    if (obj == firstRacerObj->interactObj->obj && firstRacerObj->interactObj->flags & INTERACT_FLAGS_PUSHING &&
        obj->animationID == ANIM_ROCKET_DAMAGE) {
        racer->attackType = ATTACK_SQUISHED;
    }
    if (racer->raceFinished != 0) {
        if (gRocketCutsceneTimer == 0) {
            gRocketCutsceneTimer = 1;
            racer_boss_finish(racer, &gRocketCutsceneTimer);
        }
    }
}
