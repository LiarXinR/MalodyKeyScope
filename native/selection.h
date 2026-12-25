/* Optional read-only selection adapter. Only queried on the Unity thread while
 * in Song, Inventory or Room. No Unity object kept across frames. */
#define SELECTION_API(X) \
 X(Ref,class_from_name,(Ref,const char*,const char*)) \
 X(const char*,class_get_name,(Ref)) \
 X(Ref,class_get_methods,(Ref,Ref*)) \
 X(Ref,class_get_fields,(Ref,Ref*)) \
 X(Ref,field_get_type,(Ref)) \
 X(const char*,method_get_name,(Ref)) \
 X(UInt,method_get_param_count,(Ref)) \
 X(Ref,method_get_param,(Ref,UInt)) \
 X(Ref,class_get_type,(Ref)) \
 X(Ref,type_get_object,(Ref)) \
 X(Ref,string_new,(const char*)) \
 X(Flag,class_is_assignable_from,(Ref,Ref)) \
 X(int,string_length,(Ref)) \
 X(const unsigned short*,string_chars,(Ref))
SELECTION_API(DECLARE)
static Ref chartScene, descriptionType, chartType, finder, isShown, songDesc, selected, filePath;
static Ref fileName,chartDir,findPanel,getComponent;
static Ref descField,chartField;
static int withInactive,selectionStatus;
static int named(Ref c,const char *ns,const char *name) {
    return c && equal(class_get_namespace(c),ns) && equal(class_get_name(c),name);
}
static Ref returns(Ref method) {
    if(!method) return 0;
    Ref ret=method_get_return_type(method);
    return ret?class_from_type(ret):0;
}
static int instanceGetter(Ref m) {
    if(!m || method_get_param_count(m)) return 0;
    UInt impl=0;
    const char *s=method_get_name(m);
    return (method_get_flags(m,&impl)&0x10)==0 && s && s[0]=='g' && s[1]=='e' && s[2]=='t' && s[3]=='_';
}
static int instanceField(Ref f,Ref type) {
    if(!f || (field_get_flags(f)&0x10)) return 0;
    Ref t=field_get_type(f);
    return t && class_from_type(t)==type;
}
static Ref uniqueField(Ref owner,Ref type) {
    Ref iter=0,f=0,found=0;
    while((f=class_get_fields(owner,&iter))) {
        if(!instanceField(f,type)) continue;
        if(found) return 0;
        found=f;
    }
    return found;
}
static int initSelection(void) {
    selected=finder=findPanel=getComponent=0;
    withInactive=0;
    SELECTION_API(BIND)
    Ref core=0;
    Size count=0;
    Ref *items=domain_get_assemblies(currentDomain,&count);
    if(!items || count>4096) return -1;
    for(Size i=0;i<count;i++) {
        Ref image=assembly_get_image(items[i]);
        if(image && equal(image_get_name(image),"UnityEngine.CoreModule.dll")) {core=image;break;}
    }
    if(!core) return -1;
    Ref obj=class_from_name(core,"UnityEngine","Object");
    chartScene=class_from_name(gameImage,"Malody.Scene","SceneChart");
    descriptionType=class_from_name(gameImage,"Malody.Scene.Panel","PanelSongDesc");
    Ref item=class_from_name(gameImage,"Malody.Scene.Item","ItemChart");
    if(!obj || !item || !chartScene || !descriptionType) return -4;
    Ref iter=0,m=0;
    while((m=class_get_methods(obj,&iter))) {
        UInt flags=0;
        const char *name=method_get_name(m);
        UInt n=method_get_param_count(m);
        if((!equal(name,"FindObjectOfType") && !equal(name,"FindFirstObjectByType")) ||
           (n!=1 && n!=2) || (method_get_flags(m,&flags)&0x17)!=0x16) continue;
        Ref param=method_get_param(m,0);
        if(!param || !named(class_from_type(param),"System","Type") || returns(m)!=obj) continue;
        if(n==2) {
            Ref second=method_get_param(m,1);
            if(!second || !named(class_from_type(second),"System","Boolean")) continue;
        }
        finder=m;
        withInactive=n==2;
        if(n==1) break;
    }
    // Some Unity builds strip unused Object overloads. The independent
    // SceneChart root in this game is named PanelChart.
    Ref go=class_from_name(core,"UnityEngine","GameObject");
    iter=0;
    while(go && (m=class_get_methods(go,&iter))) {
        if(method_get_param_count(m)!=1) continue;
        UInt impl=0, flags=method_get_flags(m,&impl)&0x17;
        Ref p=method_get_param(m,0);
        if(!p) continue;
        if(flags==0x16 && equal(method_get_name(m),"Find") &&
           named(class_from_type(p),"System","String") && returns(m)==go) findPanel=m;
        if(flags==6 && equal(method_get_name(m),"GetComponent") &&
           named(class_from_type(p),"System","Type") &&
           named(returns(m),"UnityEngine","Component")) getComponent=m;
    }
    if(!finder && !(findPanel && getComponent)) return -5;
    chartType=returns(class_get_method_from_name(item,"get_Chart",0));
    if(!chartType || !equal(class_get_namespace(chartType),"Malody.Chart")) return -6;
    isShown=class_get_method_from_name(chartScene,"get_IsShow",0);
    songDesc=class_get_method_from_name(chartScene,"get_SongDesc",0);
    filePath=class_get_method_from_name(chartType,"get_FilePath",0);
    chartDir=class_get_method_from_name(chartType,"get_ChartDir",0);
    fileName=class_get_method_from_name(chartType,"get_FileName",0);
    if(!instanceGetter(filePath) || !named(returns(filePath),"System","String")) filePath=0;
    if(!instanceGetter(chartDir) || !named(returns(chartDir),"System","String")) chartDir=0;
    if(!instanceGetter(fileName) || !named(returns(fileName),"System","String")) fileName=0;
    if(!instanceGetter(isShown) || !named(returns(isShown),"System","Boolean")) return -7;
    if(!filePath && !fileName) return -9;
    // Android 6.7.12 and 6.7.42 store both references as fields. The desktop interop
    // layer projects these as properties, which do not exist on Android.
    descField=class_get_field_from_name(chartScene,"SongDesc");
    if(!instanceField(descField,descriptionType)) descField=0;
    if(!descField && (!instanceGetter(songDesc) || returns(songDesc)!=descriptionType)) return -10;
    chartField=uniqueField(descriptionType,chartType);
    if(chartField) return 1;
    iter=0;
    while((m=class_get_methods(descriptionType,&iter))) {
        if(!instanceGetter(m) || returns(m)!=chartType) continue;
        if(selected) return -8;
        selected=m;
    }
    return selected?1:-8;
}
static Ref readGetter(Ref method,Ref object) {
    if(!method || !object) return 0;
    Ref exception=0;
    Ref value=runtime_invoke(method,object,0,&exception);
    return exception?0:value;
}
/* Standard JNI NewString slot as defined by jni.h (UTF-16). */
typedef struct { Ref slots[163]; Ref (*NewString)(void *,const unsigned short *,int); } JavaStrings;
static Ref statusString(JavaStrings *jni,void *env,const char *message) {
    unsigned short text[64];
    int n=0;
    while(message[n] && n<63) {text[n]=(unsigned short)message[n];n++;}
    return jni->NewString(env,text,n);
}
static Ref findScene(Ref type) {
    Ref ex=0;
    Flag inactive=0;
    Ref args[2]={type,withInactive?&inactive:0};
    Ref scene=finder?runtime_invoke(finder,0,args,&ex):0;
    if(!ex && scene && class_is_assignable_from(chartScene,object_get_class(scene))) return scene;
    if(!findPanel || !getComponent) return 0;
    ex=0;
    Ref name[1]={string_new("PanelChart")};
    Ref panel=name[0]?runtime_invoke(findPanel,0,name,&ex):0;
    if(ex || !panel) return 0;
    scene=runtime_invoke(getComponent,panel,args,&ex);
    return !ex && scene && class_is_assignable_from(chartScene,object_get_class(scene))?scene:0;
}
// Called serially on UnityMain. NewString copies this UTF-16 buffer.
static unsigned short selectionText[4096];
static Ref assemblyClass(const char *assembly,const char *ns,const char *name) {
    Size count=0;
    Ref *items=domain_get_assemblies(currentDomain,&count);
    if(items && count<=4096) for(Size i=0;i<count;i++) {
        Ref image=assembly_get_image(items[i]);
        if(image && equal(image_get_name(image),assembly)) return class_from_name(image,ns,name);
    }
    return 0;
}
static Ref protocolClass(const char *name) {
    return assemblyClass("Protocol.dll","Malody.DB",name);
}
static Ref findActive(Ref cls) {
    Ref type=class_get_type(cls);
    Flag inactive=0;
    Ref args[2]={type?type_get_object(type):0,withInactive?&inactive:0},ex=0;
    Ref scene=finder && args[0]?runtime_invoke(finder,0,args,&ex):0;
    return !ex && scene && object_get_class(scene)==cls?scene:0;
}
static Ref replayPlayer(Ref player) {
    Ref cls=class_from_name(gameImage,"Malody.Scene","SceneReplay");
    if(!cls || !player) return 0;
    Ref scene=findActive(cls),field=uniqueField(cls,player);
    if(!scene || !field) return 0;
    Ref instance=field_get_value_object(field,scene);
    return instance && class_is_assignable_from(player,object_get_class(instance))?instance:0;
}
static Ref activeRecord(int source,Ref replay) {
    if(source==RESULTS) {
        Ref cls=class_from_name(gameImage,"Malody.Scene","SceneResult");
        Ref scene=cls?findActive(cls):0,member=cls?uniqueField(cls,replay):0;
        if(!scene || !member) return 0;
        Ref rec=field_get_value_object(member,scene);
        return rec && object_get_class(rec)==replay?rec:0;
    }
    if(source!=REPLAY) return 0;
    Ref player=class_from_name(gameImage,"Malody.Play","ChartPlayer");
    Ref instance=replayPlayer(player);
    if(!instance) return 0;
    Ref current=class_get_method_from_name(player,"get_SourcePlayInfo",0);
    Ref play=returns(current),rec=0;
    if(instanceGetter(current) && play && equal(class_get_namespace(play),"Malody.Play")) {
        Ref info=readGetter(current,instance);
        Ref get=class_get_method_from_name(play,"get_Replay",0);
        if(info && class_is_assignable_from(play,object_get_class(info)) &&
           instanceGetter(get) && returns(get)==replay) rec=readGetter(get,info);
    }
    if(!rec) {
        Ref get=class_get_method_from_name(player,"get_ReplayFile",0);
        if(instanceGetter(get) && returns(get)==replay) rec=readGetter(get,instance);
    }
    return rec && object_get_class(rec)==replay?rec:0;
}
// Copy the actual replay once via its public protobuf serializer. No managed
// references survive the callback. The Java worker checks the score identity.
ENTRY Ref Java_app_keyscope_rhythm_UnityScene_readReplay(void *env,void *caller,int source) {
    (void)caller;
    if(selectionStatus!=1 || !env || !thread_current() || domain_get()!=currentDomain) return 0;
    Ref replay=protocolClass("ReplayFile");
    Ref rec=replay?activeRecord(source,replay):0;
    if(!rec) return 0;
    Ref size=class_get_method_from_name(replay,"CalculateSize",0);
    Ref ext=assemblyClass("Google.Protobuf.dll","Google.Protobuf","MessageExtensions");
    Ref encode=ext?class_get_method_from_name(ext,"ToByteString",1):0;
    UInt impl=0;
    if(!size || !named(returns(size),"System","Int32") || (method_get_flags(size,&impl)&0x10) ||
       !encode || (method_get_flags(encode,&impl)&0x17)!=0x16 ||
       !named(returns(encode),"Google.Protobuf","ByteString")) return 0;
    Ref arg=method_get_param(encode,0);
    if(!arg || !named(class_from_type(arg),"Google.Protobuf","IMessage") ||
       !class_is_assignable_from(class_from_type(arg),replay)) return 0;
    Ref convert=class_get_method_from_name(returns(encode),"ToBase64",0);
    if(!convert || (method_get_flags(convert,&impl)&0x10) || !named(returns(convert),"System","String")) return 0;
    Word bytes=0;
    if(!scalar(readGetter(size,rec),4,&bytes) || !bytes || bytes>4194304) return 0;
    Ref args[1]={rec},ex=0;
    Ref data=runtime_invoke(encode,0,args,&ex);
    if(ex || !data || object_get_class(data)!=returns(encode)) return 0;
    Ref text=readGetter(convert,data);
    if(!text || string_length(text)!=(int)(((UInt)bytes+2)/3*4)) return 0;
    const unsigned short *chars=string_chars(text);
    JavaStrings *jni=*(JavaStrings**)env;
    return chars?jni->NewString(env,chars,string_length(text)):0;
}
static Ref resultKey(JavaStrings *jni,void *env,int source) {
    Ref replay=protocolClass("ReplayFile"),score=protocolClass("ScoreRecord");
    if(!replay || !score) return 0;
    Ref rec=activeRecord(source,replay);
    if(!rec) return 0;
    Ref getHash=class_get_method_from_name(replay,"get_ChartHash",0);
    Ref getScore=class_get_method_from_name(replay,"get_Score",0);
    Ref getPoints=class_get_method_from_name(score,"get_Score",0);
    Ref getTime=class_get_method_from_name(score,"get_Time",0);
    if(!instanceGetter(getHash) || !named(returns(getHash),"System","String") ||
       !instanceGetter(getScore) || returns(getScore)!=score ||
       !instanceGetter(getPoints) || !named(returns(getPoints),"System","UInt32") ||
       !instanceGetter(getTime) || !named(returns(getTime),"System","UInt32")) return 0;
    Ref saved=readGetter(getScore,rec);
    Word points=0,time=0;
    if(!saved || object_get_class(saved)!=score || !scalar(readGetter(getPoints,saved),4,&points) ||
        !scalar(readGetter(getTime,saved),4,&time)) return 0;
    Ref hash=readGetter(getHash,rec);
    if(!hash || string_length(hash)!=32) return 0;
    const unsigned short *chars=string_chars(hash);
    if(!chars) return 0;
    for(int i=0;i<32;i++) selectionText[i]=chars[i];
    selectionText[32]=selectionText[43]='/';
    for(int i=42;i>=33;i--) {
        selectionText[i]='0'+(UInt)points%10;points=(UInt)points/10;
        selectionText[i+11]='0'+(UInt)time%10;time=(UInt)time/10;
    }
    return jni->NewString(env,selectionText,54);
}
static Ref roomScene,roomInfo,roomMember,roomHash,roomSong,roomPlayer,playerMember,sharedInfo;
static Ref roomSongType,roomSongField,isLocalChart;
static Ref roomSelection(JavaStrings *jni,void *env) {
    if(!roomHash) {
        roomScene=class_from_name(gameImage,"Malody.Scene","SceneRoom");
        roomInfo=protocolClass("RoomInfo");
        roomPlayer=class_from_name(gameImage,"Malody.Scene.MP","PanelRoomPlayer");
        if(!roomScene) return statusString(jni,env,"\n!room class");
        if(!roomInfo) return statusString(jni,env,"\n!room protocol");
        if(!finder) return statusString(jni,env,"\n!room finder");
        roomMember=uniqueField(roomScene,roomInfo);
        roomSongType=class_from_name(gameImage,"Malody.Scene.MP","PanelRoomSong");
        roomSongField=roomSongType?uniqueField(roomScene,roomSongType):0;
        isLocalChart=roomSongField?class_get_method_from_name(roomSongType,"get_IsLocalChart",0):0;
        if(!instanceGetter(isLocalChart) || !named(returns(isLocalChart),"System","Boolean")) isLocalChart=0;
        playerMember=roomPlayer?uniqueField(roomScene,roomPlayer):0;
        sharedInfo=roomPlayer?class_get_method_from_name(roomPlayer,"get_SharedRoomInfo",0):0;
        if(!instanceGetter(sharedInfo) || returns(sharedInfo)!=roomInfo) sharedInfo=0;
        if(!roomMember && !(playerMember && sharedInfo)) return statusString(jni,env,"\n!room field");
        Ref hash=class_get_method_from_name(roomInfo,"get_ChartHash",0);
        if(!instanceGetter(hash) || !named(returns(hash),"System","String")) return statusString(jni,env,"\n!room hash");
        roomSong=class_get_method_from_name(roomInfo,"get_SongId",0);
        if(!instanceGetter(roomSong) || !named(returns(roomSong),"System","UInt32")) roomSong=0;
        roomHash=hash;
    }
    Ref scene=findActive(roomScene);
    if(!scene) return statusString(jni,env,"\n!room scene");
    Ref data=roomMember?field_get_value_object(roomMember,scene):0;
    if(!data && playerMember && sharedInfo) {
        Ref player=field_get_value_object(playerMember,scene);
        if(player && object_get_class(player)==roomPlayer) data=readGetter(sharedInfo,player);
    }
    if(!data || object_get_class(data)!=roomInfo) return statusString(jni,env,"\n!room info");
    Ref hash=readGetter(roomHash,data);
    if(!hash || !string_length(hash)) return statusString(jni,env,"\nclosed");
    if(string_length(hash)!=32) return statusString(jni,env,"\n!room format");
    Word song=0;
    scalar(readGetter(roomSong,data),4,&song);
    Word local=1;
    if(isLocalChart) {
        Ref panel=field_get_value_object(roomSongField,scene);
        if(panel && object_get_class(panel)==roomSongType) scalar(readGetter(isLocalChart,panel),1,&local);
    }
    const unsigned short *chars=string_chars(hash);
    if(!chars) return 0;
    selectionText[0]=local?'@':'?';
    for(int i=0;i<32;i++) {
        unsigned short ch=chars[i];
        if(ch>='A' && ch<='F') ch+=32;
        if(!(ch>='a' && ch<='f') && !(ch>='0' && ch<='9')) return statusString(jni,env,"\n!room format");
        selectionText[1+i]=ch;
    }
    selectionText[33]='/';
    for(int i=43;i>=34;i--) {selectionText[i]='0'+(UInt)song%10;song=(UInt)song/10;}
    return jni->NewString(env,selectionText,44);
}
/* Read playback position without collecting inputs or judgement counters. */
static Ref liveGetter(Ref obj,const char *name) {
    if(!obj) return 0;
    Ref method=class_get_method_from_name(object_get_class(obj),name,0);
    return instanceGetter(method)?readGetter(method,obj):0;
}
static int liveNumber(Ref obj,const char *name,int *value) {
    Word word=0;
    if(!scalar(liveGetter(obj,name),4,&word)) return 0;
    *value=(int)word;
    return 1;
}
static Ref liveItem(Ref list,int index) {
    if(!list) return 0;
    Ref m=class_get_method_from_name(object_get_class(list),"get_Item",1);
    UInt impl=0;
    if(!m || (method_get_flags(m,&impl)&0x10) || !named(class_from_type(method_get_param(m,0)),"System","Int32")) return 0;
    Ref args[1]={&index},ex=0;
    Ref value=runtime_invoke(m,list,args,&ex);
    return ex?0:value;
}
static int liveAppend(int n,int value) {
    selectionText[n++]=',';
    if(value<0) selectionText[n++]='-';
    UInt v=value<0?0-(UInt)value:(UInt)value;
    int begin=n;
    do { selectionText[n++]='0'+v%10;v/=10; } while(v);
    for(int i=begin,j=n-1;i<j;i++,j--) {
        unsigned short temp=selectionText[i];selectionText[i]=selectionText[j];selectionText[j]=temp;
    }
    return n;
}
// Replay records already include the final note. Use the current judgement
// clock (chart ms) from the supported player, never the last record.
static int replayPosition(void) {
    Ref clock=class_from_name(gameImage,"Malody.Play","bmp");
    Ref getter=clock?class_get_method_from_name(clock,"get_JudgeTime",0):0;
    UInt impl=0;
    if(!getter || method_get_param_count(getter) || (method_get_flags(getter,&impl)&0x17)!=0x16 ||
            !named(returns(getter),"System","Int32")) return -100000000;
    Ref ex=0,boxed=runtime_invoke(getter,0,0,&ex);
    Word word=0;
    if(ex || !scalar(boxed,4,&word)) return -100000000;
    int time=(int)word;
    return time>=-86400000 && time<=86400000?time:-100000000;
}
static int liveRate(Ref info);
static Ref liveSample(JavaStrings *jni,void *env,int watching) {
    Ref player=class_from_name(gameImage,"Malody.Play","ChartPlayer");
    Ref instance=watching?replayPlayer(player):(player?findActive(player):0);
    if(!instance) return statusString(jni,env,"!player");
    Ref info=liveGetter(instance,"get_SourcePlayInfo");
    Ref replay=watching?liveGetter(info,"get_Replay"):0;
    if(!replay) replay=liveGetter(instance,"get_ReplayFile");
    Ref hash=watching?liveGetter(replay,"get_ChartHash"):0;
    if(!hash || !named(object_get_class(hash),"System","String") || string_length(hash)!=32)
        hash=liveGetter(liveGetter(instance,"get_LoadedChart"),"get_Hash");
    if(!hash || !named(object_get_class(hash),"System","String") || string_length(hash)!=32)
        hash=liveGetter(replay,"get_ChartHash");
    if(!hash || !named(object_get_class(hash),"System","String") || string_length(hash)!=32)
        hash=liveGetter(liveGetter(instance,"get_Score"),"get_ChartHash");
    if(!hash || !named(object_get_class(hash),"System","String") || string_length(hash)!=32)
        return statusString(jni,env,"!chart");
    const unsigned short *chars=string_chars(hash);
    if(!chars) return 0;
    for(int i=0;i<32;i++) selectionText[i]=chars[i];
    int rate=liveRate(info);
    Word playing=0;
    scalar(liveGetter(instance,"get_IsPlaying"),1,&playing);
    int ms=watching?replayPosition():-100000000,size=0;
    Ref list=watching?0:liveGetter(replay,"get_Records");
    if(liveNumber(list,"get_Count",&size) && size>0 && size<=400000){
        Ref row=liveItem(list,size-1);
        int time=0;
        if(liveNumber(row,"get_Time",&time) && time>=-86400000 && time<=86400000) ms=time;
    }
    int n=liveAppend(liveAppend(liveAppend(32,rate),ms),playing?1:0);
    return jni->NewString(env,selectionText,n);
}
ENTRY Ref Java_app_keyscope_rhythm_UnityScene_readReplayClock(void *env,void *caller) {
    (void)caller;
    if(ready!=1 || !env || !thread_current() || domain_get()!=currentDomain) return 0;
    if(selectionStatus!=1) selectionStatus=initSelection();
    return selectionStatus==1?liveSample(*(JavaStrings**)env,env,1):0;
}
ENTRY Ref Java_app_keyscope_rhythm_UnityScene_readSelectedPath(void *env,void *caller,int source) {
    (void)caller;
    if(ready!=1 || !env || !thread_current() || domain_get()!=currentDomain) return 0;
    if(selectionStatus!=1) selectionStatus=initSelection();
    JavaStrings *jni=*(JavaStrings**)env;
    if(selectionStatus!=1) {
        const char *error="\n!core";
        if(selectionStatus==-3) error="\n!api";
        if(selectionStatus==-4) error="\n!types";
        if(selectionStatus==-5) error="\n!finder";
        if(selectionStatus==-6) error="\n!chart type";
        if(selectionStatus==-7) error="\n!visibility";
        if(selectionStatus==-8) error="\n!chart member";
        if(selectionStatus==-9) error="\n!file member";
        if(selectionStatus==-10) error="\n!description";
        return statusString(jni,env,error);
    }
    if(source==PLAYING) return liveSample(jni,env,0);
    if(source==ROOM) return roomSelection(jni,env);
    if(source==RESULTS || source==REPLAY) return resultKey(jni,env,source);
    Ref type=class_get_type(chartScene);
    Ref reflected=type?type_get_object(type):0;
    if(!reflected) return 0;
    Ref scene=findScene(reflected);
    if(!scene) return statusString(jni,env,"\nclosed");
    Word show=0;
    if(!scalar(readGetter(isShown,scene),1,&show)) return 0;
    if(!show) return statusString(jni,env,"\nclosed");
    Ref desc=descField?field_get_value_object(descField,scene):readGetter(songDesc,scene);
    if(!desc || !class_is_assignable_from(descriptionType,object_get_class(desc)))
        return statusString(jni,env,"\nvisible");
    Ref chart=chartField?field_get_value_object(chartField,desc):readGetter(selected,desc);
    if(!chart || !class_is_assignable_from(chartType,object_get_class(chart)))
        return statusString(jni,env,"\nvisible");
    // Copy all fields during the same Unity callback. Never retain a managed
    // object between polls. Reject embedded separators and excessive paths.
    Ref getters[3]={filePath,chartDir,fileName};
    unsigned short *text=selectionText;
    int used=0;
    for(int i=0;i<3;i++) {
        if(i) text[used++]='\n';
        Ref s=readGetter(getters[i],chart);
        if(!s || !named(object_get_class(s),"System","String")) continue;
        int length=string_length(s);
        if(length<=0 || length>4093-used) continue;
        const unsigned short *chars=string_chars(s);
        if(!chars) continue;
        for(int j=0;j<length;j++) {
            if(!chars[j] || chars[j]=='\n' || chars[j]=='\r') return 0;
            text[used++]=chars[j];
        }
    }
    return used>2?jni->NewString(env,text,used):statusString(jni,env,"\nvisible");
}

// Optional audio-rate reader. Identify the Local provider by signature,
// then use its selected ModMask or the saved PanelTurbo instance, never scroll speed.
static Ref localGetter,localType,modGetter,modType,speedGetter,turboField;
static int rateReady,modBytes;
static Word rush,dash,slow;
static int initRate(void) {
    Ref panel=class_from_name(gameImage,"Malody.Scene.Panel","PanelTurbo");
    Ref turbo=panel?returns(class_get_method_from_name(panel,"SaveToPlayInfo",0)):0;
    if(!turbo || !equal(class_get_namespace(turbo),"Malody.Play")) return -1;
    Ref player=class_from_name(gameImage,"Malody.Play","ChartPlayer");
    Ref source=player?class_get_method_from_name(player,"get_SourcePlayInfo",0):0;
    localType=instanceGetter(source)?returns(source):0;
    if(!localType || !equal(class_get_namespace(localType),"Malody.Play")) return -1;
    localGetter=class_get_method_from_name(localType,"get_Local",0);
    UInt impl=0;
    if(returns(localGetter)!=localType || (method_get_flags(localGetter,&impl)&0x17)!=0x16 ||
       returns(class_get_method_from_name(localType,"get_Chart",0))!=chartType) return -1;
    modGetter=class_get_method_from_name(localType,"get_Mod",0);
    speedGetter=class_get_method_from_name(localType,"get_PlaySpeed",0);
    turboField=uniqueField(localType,turbo);
    modType=returns(modGetter);
    if(!turboField || !instanceGetter(modGetter) || !instanceGetter(speedGetter) ||
       !named(returns(speedGetter),"System","Single") ||
       !named(modType,"Malody.Play","ModMask") || !class_is_enum(modType)) return -1;
    modBytes=class_value_size(modType,&impl);
    if(modBytes!=1 && modBytes!=2 && modBytes!=4 && modBytes!=8) return -1;
    if(!literal(modType,"Rush",modBytes,&rush) || !literal(modType,"Dash",modBytes,&dash) ||
       !literal(modType,"Slow",modBytes,&slow) || !rush || !dash || !slow) return -1;
    return 1;
}
// A saved Turbo overrides speed mods even at 1.00x. During play use the
// active player's own settings, since a replay can differ from Local.
static int hasTurbo(Ref info) {
    return info && turboField && class_is_assignable_from(localType,object_get_class(info)) &&
        field_get_value_object(turboField,info);
}
static int fixedRate(Word flags) {
    return flags&rush?150:(flags&dash?120:(flags&slow?80:100));
}
static int liveRate(Ref info) {
    Ref speed=liveGetter(info,"get_PlaySpeed");
    float *s=speed && named(object_get_class(speed),"System","Single")?(float*)object_unbox(speed):0;
    int rate=s && *s>=0.05f && *s<=10.0f?(int)(*s*100.0f+0.5f):100;
    if(rate!=100 || !info) return rate;
    if(!rateReady) rateReady=initRate();
    if(hasTurbo(info)) return rate;
    Ref flags=liveGetter(info,"get_ModForPlay");
    if(!flags || !class_is_enum(object_get_class(flags))) return rate;
    UInt impl=0;Word v=0;
    int bytes=class_value_size(object_get_class(flags),&impl);
    if(bytes<1 || bytes>8 || !scalar(flags,bytes,&v)) return rate;
    if(rateReady==1 && object_get_class(flags)==modType) return fixedRate(v);
    // Preserve the older HUD fallback when the named mod enum is unavailable.
    return v&32?150:(v&16?120:(v&256?80:100));
}
// Positive hundredths for fixed mods, negative hundredths for Turbo. Zero is unknown.
ENTRY int Java_app_keyscope_rhythm_UnityScene_readRate(void *env,void *caller) {
    (void)env; (void)caller;
    if(selectionStatus!=1 || !thread_current() || domain_get()!=currentDomain) return 0;
    if(!rateReady) rateReady=initRate();
    if(rateReady!=1) return 0;
    Ref ex=0,info=runtime_invoke(localGetter,0,0,&ex);
    if(ex || !info || object_get_class(info)!=localType) return 0;
    if(hasTurbo(info)) {
        Ref boxed=readGetter(speedGetter,info);
        if(!boxed || object_get_class(boxed)!=returns(speedGetter)) return 0;
        float *p=(float*)object_unbox(boxed);
        if(!p || !(*p>=0.05f && *p<=10.0f)) return 0;
        return -(int)(*p*100.0f+0.5f);
    }
    Ref mod=readGetter(modGetter,info);
    Word flags=0;
    if(!mod || object_get_class(mod)!=modType || !scalar(mod,modBytes,&flags)) return 0;
    return fixedRate(flags);
}
