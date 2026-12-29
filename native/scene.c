/* Malody V ARM64. Read the single public scene enum getter identified
 * by the PC bridge. Called serially from the Unity game loop; no patching,
 * loading of game libraries, address tables or writes to game objects. */
#ifdef __RENDERSCRIPT__
#pragma version(1)
#pragma rs java_package_name(app.keyscope.rhythm)
#define ENTRY static __attribute__((used))
#else
#define ENTRY __attribute__((visibility("default")))
#endif

typedef void *Ref;
typedef unsigned long long Word;
typedef __SIZE_TYPE__ Size;
typedef unsigned int UInt;
typedef _Bool Flag;

enum { WAIT=-1, SCANNING=-2, MISSING_API=-3, WRONG_THREAD=-4,
       NO_GETTER=-5, INVOKE_FAILED=-6, NO_GAME_LIBRARY=-7,
       OTHER=0, SELECTED=1, PLAYING=2, RESULTS=3, HOME=4, ROOM=5, REPLAY=6 };

static int equal(const char *a, const char *b) {
    if (!a || !b) return 0;
    while (*a && *a==*b) { ++a; ++b; }
    return *a==*b;
}

#ifndef SCENE_TEST
extern void *dlopen(const char *, int);
extern void *dlsym(void *, const char *);
static Ref library;
static _Atomic(Ref) notifiedLibrary;
static _Atomic(int) subscribed;
typedef void (*LibraryLoaded)(const char *,void *);
static void gameLibraryLoaded(const char *name,void *handle) {
    if(!handle || !name) return;
    const char *file=name;
    for(const char *p=name;*p;p++) if(*p=='/') file=p+1;
    if(equal(file,"libil2cpp.so"))
        notifiedLibrary=handle;
}
/* LSPosed module lifecycle notification only. No function replacement. */
ENTRY LibraryLoaded native_init(const void *entries) {
    (void)entries;
    subscribed=1;
    return gameLibraryLoaded;
}
#endif

/* These are public libil2cpp C API declarations. Only names used below
 * are requested. No guesses if the device build lacks a required export. */
#define APIS(X) \
 X(Ref,thread_current,(void)) \
 X(Ref,domain_get,(void)) \
 X(Ref*,domain_get_assemblies,(Ref,Size*)) \
 X(Ref,assembly_get_image,(Ref)) \
 X(const char*,image_get_name,(Ref)) \
 X(Size,image_get_class_count,(Ref)) \
 X(Ref,image_get_class,(Ref,Size)) \
 X(const char*,class_get_namespace,(Ref)) \
 X(Ref,class_get_method_from_name,(Ref,const char*,int)) \
 X(Ref,method_get_class,(Ref)) \
 X(UInt,method_get_flags,(Ref,UInt*)) \
 X(Ref,method_get_return_type,(Ref)) \
 X(Ref,class_from_type,(Ref)) \
 X(Flag,class_is_enum,(Ref)) \
 X(int,class_value_size,(Ref,UInt*)) \
 X(Ref,class_get_field_from_name,(Ref,const char*)) \
 X(int,field_get_flags,(Ref)) \
 X(Ref,field_get_value_object,(Ref,Ref)) \
 X(Ref,object_get_class,(Ref)) \
 X(Ref,object_unbox,(Ref)) \
 X(Ref,runtime_invoke,(Ref,Ref,Ref*,Ref*))

#ifndef SCENE_TEST
#define DECLARE(ret,name,params) static ret (*name)params;
APIS(DECLARE)
#define BIND(ret,name,params) name=(ret (*)params)dlsym(library,"il2cpp_" #name); if (!name) return MISSING_API;
static int bindApi(void) {
    /* Android LP64: RTLD_NOW | RTLD_NOLOAD. Never initialize Unity ourselves. */
    if (!library) library=notifiedLibrary;
    if (!library) library=dlopen("libil2cpp.so",2|4);
    if (!library) return subscribed?-8:NO_GAME_LIBRARY;
    APIS(BIND)
    return 1;
}
#else
#include "scene_fixture.h"
#endif

typedef struct {
    Ref method;
    Ref type;
    int bytes;
    Word song,inventory,play,result,home,room,lobby,replay;
    int hasInventory,hasHome,hasRoom,hasLobby,hasReplay;
} SceneReader;
static SceneReader reader;
static Ref currentDomain, gameImage;
static Size indexNext, classCount;
/* Keep a real initialized data section for older Android SDK linkers. */
static volatile int bound=-1;
static int ready;

static int scalar(Ref object,int bytes,Word *out) {
    if(!object) return 0;
    UInt alignment=0;
    if(class_value_size(object_get_class(object),&alignment)!=bytes) return 0;
    const unsigned char *data=(const unsigned char*)object_unbox(object);
    if(!data) return 0;
    Word value=0;
    for(int i=0;i<bytes;i++) value|=(Word)data[i]<<(8*i);
    *out=value;
    return 1;
}
static int literal(Ref type,const char *name,int bytes,Word *out) {
    Ref f=class_get_field_from_name(type,name);
    /* Public static literal fields only. */
    if(!f || (field_get_flags(f)&0x57)!=0x56) return 0;
    return scalar(field_get_value_object(f,0),bytes,out);
}
// Discover the optional skin query during the existing incremental scan.
// Keep metadata only, never a reference to the active skin or its owner.
static Ref skinOwner,skinQuery;
static int ambiguousSkin;
static int candidate(Ref cls) {
    if(cls && equal(class_get_namespace(cls),"Malody.Skin")){
        Ref m=class_get_method_from_name(cls,"SkinInUseForMode",2);
        UInt impl=0;
        if(m && method_get_class(m)==cls && (method_get_flags(m,&impl)&0x17)==6){
            if(skinQuery && skinQuery!=m)ambiguousSkin=1;
            skinOwner=cls;skinQuery=m;
        }
        return 0;
    }
    if(!cls || !equal(class_get_namespace(cls),"Malody.Scene")) return 0;
    Ref getter=class_get_method_from_name(cls,"get_CurrentScene",0);
    if(!getter || method_get_class(getter)!=cls) return 0;
    UInt impl=0;
    if((method_get_flags(getter,&impl)&0x17)!=0x16) return 0;
    Ref ret=method_get_return_type(getter);
    Ref type=ret?class_from_type(ret):0;
    if(!type || !class_is_enum(type)) return 0;
    UInt alignment=0;
    int bytes=class_value_size(type,&alignment);
    if(bytes!=1 && bytes!=2 && bytes!=4 && bytes!=8) return 0;
    Word song=0,play=0,result=0;
    if(!literal(type,"Song",bytes,&song) || !literal(type,"Play",bytes,&play) ||
       !literal(type,"Result",bytes,&result) || song==play || play==result || song==result) return 0;
    if(reader.method) return -1; /* ambiguous */
    reader.method=getter;
    reader.type=type;
    reader.bytes=bytes;
    reader.song=song; reader.play=play; reader.result=result;
    reader.hasInventory=literal(type,"Inventory",bytes,&reader.inventory);
    reader.hasHome=literal(type,"Home",bytes,&reader.home);
    reader.hasRoom=literal(type,"Room",bytes,&reader.room);
    reader.hasReplay=literal(type,"Replay",bytes,&reader.replay);
    reader.hasLobby=literal(type,"Lobby",bytes,&reader.lobby);
    if((reader.hasInventory && reader.inventory==play) ||
       (reader.hasHome && reader.home==play)) return -1;
    return 1;
}
static int findImage(Ref domain) {
    Size count=0;
    Ref *assemblies=domain_get_assemblies(domain,&count);
    if(!assemblies || !count || count>4096) return WAIT;
    for(Size i=0;i<count;i++) {
        Ref image=assembly_get_image(assemblies[i]);
        if(!image || !equal(image_get_name(image),"Assembly-CSharp.dll")) continue;
        classCount=image_get_class_count(image);
        if(!classCount || classCount>100000) return NO_GETTER;
        gameImage=image;
        currentDomain=domain;
        return 1;
    }
    return WAIT;
}

ENTRY int Java_app_keyscope_rhythm_UnityScene_readScene(void *env,void *cls) {
    (void)env; (void)cls;
    if(bound!=1) {
        int status=bindApi();
        if(status!=1) return status;
        bound=1;
    }
    if(!thread_current()) return WRONG_THREAD;
    Ref domain=domain_get();
    if(!domain) return WAIT;
    if(currentDomain && currentDomain!=domain) return NO_GETTER;
    if(!gameImage) {
        int status=findImage(domain);
        if(status!=1) return status;
    }
    if(!ready) {
        /* Split lookup across frames. Repeated reads only invoke the getter. */
        Size end=indexNext+96;
        while(indexNext<classCount && indexNext<end) {
            if(candidate(image_get_class(gameImage,indexNext++))<0) {
                ready=-1;
                return NO_GETTER;
            }
        }
        if(indexNext<classCount) return SCANNING;
        ready=reader.method?1:-1;
    }
    if(ready!=1) return NO_GETTER;
    Ref exception=0;
    Ref boxed=runtime_invoke(reader.method,0,0,&exception);
    Word value=0;
    if(exception || !boxed || object_get_class(boxed)!=reader.type ||
       !scalar(boxed,reader.bytes,&value)) return INVOKE_FAILED;
    if(value==reader.play) return PLAYING;
    if(reader.hasReplay && value==reader.replay) return REPLAY;
    if(value==reader.song || (reader.hasInventory && value==reader.inventory)) return SELECTED;
    if(value==reader.result) return RESULTS;
    if(reader.hasRoom && value==reader.room) return ROOM;
    if(reader.hasLobby && value==reader.lobby) return HOME;
    if(reader.hasHome && value==reader.home) return HOME;
    return OTHER;
}

#ifndef SCENE_TEST
#include "selection.h"
// The portable host declares these methods in the same loader as the game.
ENTRY int Java_app_keyscope_host_HostScene_readScene(void *e,void *c) {
    return Java_app_keyscope_rhythm_UnityScene_readScene(e,c);
}
ENTRY Ref Java_app_keyscope_host_HostScene_readSelectedPath(void *e,void *c,int s) {
    return Java_app_keyscope_rhythm_UnityScene_readSelectedPath(e,c,s);
}
ENTRY int Java_app_keyscope_host_HostScene_readRate(void *e,void *c) {
    return Java_app_keyscope_rhythm_UnityScene_readRate(e,c);
}
ENTRY Ref Java_app_keyscope_host_HostScene_readReplay(void *e,void *c,int s) {
    return Java_app_keyscope_rhythm_UnityScene_readReplay(e,c,s);
}
ENTRY Ref Java_app_keyscope_host_HostScene_readReplayClock(void *e,void *c) {
    return Java_app_keyscope_rhythm_UnityScene_readReplayClock(e,c);
}
#endif
