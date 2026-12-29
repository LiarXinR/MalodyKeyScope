/* Test-only IL2CPP stand-in, never packaged. Use arbitrary scene IDs. */
static int active=42,roomValue=71,watchValue=72;
static int replayScene,playerType,playerField,sourceInfo,originalReplay;
static int intType;
static int skinManager,skinBase,skinInstance,skinType,skinMethod,skinDir,keyMode,keyEnum=6;
static unsigned short testPath[]={'a','/','S','k','i','n',0};
static Ref class_get_parent(Ref c){return c==&skinManager?&skinBase:0;}
static int getRows,getLength,getElement,rowList,row,getTime;
static int ruleLevel=2,rulePro=0,ruleConst=64,getRuleLevel,getRulePro,recordedLevel=4,recordedMask=64;
static int simOne=1,simTime=1234;
static int playClock,judgeGetter,judgeTime=7100;
static int song=15, play=81, result=37, home=42, inventory=98, exceptionFlag;
static int core, objType, sceneType, descType, itemType, mapType, boolType, stringType, systemType;
static int findMethod, getChart, shownMethod, descMethod, selectionMethod, pathMethod;
static int dirMethod, nameMethod;
static int descMember, chartMember, extraMember, turboMember;
static int infoType,maskType,turboPanel,turboType,floatType,getLocal,getMod,getSpeed,saveTurbo;
static int rushMask=4,dashMask=8,slowMask=16,flipMask=128,chosenMask;
static float audioSpeed;
static int turboEnabled;
static unsigned short dirString[]={'a',0};
static unsigned char visible=1;
static unsigned short ex1[]={'a','/','1','.','m','c',0};
static unsigned short ex2[]={'a','/','2','.','m','c',0};
static int protocol,session,roomData,roomField,roomSongPanel,roomSongMember,isLocal,hashGetter;
static int resultScene,replayField,replayType,scoreType,scoreGetter,pointsGetter,timeGetter,uintType;
static unsigned char hasFile;
static int points=470000,timestamp=1234;
static unsigned short digestText[32];
static Ref assembly[3];
static int bindApi(void){return 1;}
static Ref thread_current(void){return &active;}
static Ref domain_get(void){return &active;}
static Ref *domain_get_assemblies(Ref d,Size *n){*n=3;assembly[0]=d;assembly[1]=&core;assembly[2]=&protocol;return assembly;}
static Ref assembly_get_image(Ref a){return a;}
static const char *image_get_name(Ref i){return i==&core?"UnityEngine.CoreModule.dll":i==&protocol?"Protocol.dll":"Assembly-CSharp.dll";}
static Size image_get_class_count(Ref i){return 101;}
static Ref image_get_class(Ref i,Size n){return n==98?i:n==99?&skinManager:0;}
static const char *class_get_namespace(Ref c){if(c==&skinManager||c==&skinType)return "Malody.Skin";
    if(c==&mapType||c==&keyMode)return "Malody.Chart";
    if(c==&intType)return "System";
    if(c==&infoType || c==&maskType || c==&turboType)return "Malody.Play";
    if(c==&floatType || c==&uintType)return "System";
    if(c==&systemType || c==&boolType || c==&stringType)return "System";
    return "Malody.Scene";}
static Ref class_get_method_from_name(Ref c,const char *name,int argc){if(c==&skinManager&&argc==2&&equal(name,"SkinInUseForMode"))return &skinMethod;
    if(c==&skinType&&argc==0&&equal(name,"get_BaseDir"))return &skinDir;
    if(c==&itemType && equal(name,"get_Chart"))return &getChart;
    if(c==&playClock && equal(name,"get_JudgeTime"))return &judgeGetter;
    if(c==&playerType && equal(name,"get_ReplayFile"))return &originalReplay;
    if(c==&replayType && equal(name,"get_Records"))return &getRows;
    if((c==&rowList) && equal(name,"get_Count"))return &getLength;
    if((c==&rowList) && equal(name,"get_Item"))return &getElement;
    if(c==&row && equal(name,"get_Time"))return &getTime;
    if(c==&sceneType && equal(name,"get_IsShow"))return &shownMethod;
    if(c==&playerType && equal(name,"get_SourcePlayInfo"))return &sourceInfo;
    if(c==&infoType && equal(name,"get_Replay"))return &originalReplay;
    if(c==&roomSongPanel && equal(name,"get_IsLocalChart"))return &isLocal;
    if((c==&roomData || c==&replayType) && equal(name,"get_ChartHash"))return &hashGetter;
    if(c==&replayType && equal(name,"get_Score"))return &scoreGetter;
    if(c==&scoreType && equal(name,"get_Pro"))return &getRulePro;
    if((c==&scoreType||c==&infoType) && equal(name,"get_Level"))return &getRuleLevel;
    if(c==&scoreType && equal(name,"get_Mod"))return &getMod;
    if(c==&scoreType && equal(name,"get_Score"))return &pointsGetter;
    if(c==&scoreType && equal(name,"get_Time"))return &timeGetter;
    if(c==&infoType && equal(name,"get_Local"))return &getLocal;
    if(c==&infoType && equal(name,"get_Chart"))return &getChart;
    if(c==&infoType && (equal(name,"get_Mod") || equal(name,"get_ModForPlay")))return &getMod;
    if(c==&infoType && equal(name,"get_PlaySpeed"))return &getSpeed;
    if(c==&turboPanel && equal(name,"SaveToPlayInfo"))return &saveTurbo;
    if(c==&mapType && equal(name,"get_FilePath"))return &pathMethod;
    if(c==&mapType && equal(name,"get_FileName"))return &nameMethod;
    if(c==&mapType && equal(name,"get_ChartDir"))return &dirMethod;
    return argc==0 && equal(name,"get_CurrentScene")?c:0;}
static Ref method_get_class(Ref m){return m==&skinMethod?&skinManager:m;}
static UInt method_get_flags(Ref m,UInt *p){return m==&active || m==&findMethod || m==&getLocal || m==&judgeGetter?0x16:6;}
static Ref method_get_return_type(Ref m){
    if(m==&skinMethod)return &skinType;
    if(m==&skinDir)return &stringType;
    if(m==&judgeGetter)return active==86?&floatType:&intType;
    if(m==&sourceInfo)return &infoType;
    if(m==&originalReplay)return &replayType;
    if(m==&hashGetter)return &stringType;
    if(m==&isLocal)return &boolType;
    if(m==&scoreGetter)return &scoreType;
    if(m==&pointsGetter || m==&timeGetter)return &uintType;
    if(m==&getLocal)return &infoType;
    if(m==&getMod)return &maskType;
    if(m==&getSpeed)return &floatType;
    if(m==&saveTurbo)return &turboType;
    if(m==&findMethod)return &objType;
    if(m==&shownMethod)return &boolType;
    if(m==&getChart || m==&selectionMethod)return &mapType;
    if(m==&pathMethod || m==&nameMethod || m==&dirMethod)return &stringType;
    if(m==&descMethod)return &descType;
    return m;
}
static Ref class_from_type(Ref t){return t;}
static Flag class_is_assignable_from(Ref a,Ref b){return a==b;}
static Ref string_new(const char *text){return 0;}
static Flag class_is_enum(Ref c){return 1;}
static int class_value_size(Ref c,UInt *align){return c==&boolType?1:4;}
static Ref class_get_field_from_name(Ref t,const char *name) {
    if(t==&sceneType && equal(name,"SongDesc"))return &descMember;
    if(t==&maskType && equal(name,"Const"))return &ruleConst;
    if(t==&maskType && equal(name,"Rush"))return &rushMask;
    if(t==&maskType && equal(name,"Dash"))return &dashMask;
    if(t==&maskType && equal(name,"Slow"))return &slowMask;
    if(t==&maskType && equal(name,"Flip"))return &flipMask;
    if(t==&keyMode&&equal(name,"Key"))return &keyEnum;
    if(equal(name,"Song"))return &song;
    if(equal(name,"Room"))return &roomValue;
    if(equal(name,"Replay"))return &watchValue;
    if(equal(name,"Play"))return &play;
    if(equal(name,"Result"))return &result;
    if(equal(name,"Home"))return &home;
    if(equal(name,"Inventory"))return &inventory;
    return 0;
}
static Ref class_get_fields(Ref c,Ref *iter){
    if(c==&skinBase)return *iter?0:(*iter=&skinInstance);
    if(c==&replayScene)return *iter?0:(*iter=&playerField);
    if(c==&session) {
        if(!*iter)return *iter=&roomField;
        if(*iter==&roomField)return *iter=&roomSongMember;
        return 0;
    }
    if(c==&resultScene)return *iter?0:(*iter=&replayField);
    if(!*iter) return *iter=&extraMember;
    if(*iter!=&extraMember) return 0;
    return *iter=c==&descType?&chartMember:&turboMember;
}
static Ref field_get_type(Ref f){
    if(f==&skinInstance)return &skinManager;
    if(f==&playerField)return &playerType;
    if(f==&roomField)return &roomData;
    if(f==&roomSongMember)return &roomSongPanel;
    if(f==&replayField)return &replayType;
    if(f==&descMember)return &descType;
    if(f==&chartMember)return &mapType;
    if(f==&turboMember)return &turboType;
    return &stringType;
}
static int field_get_flags(Ref f){if(f==&skinInstance)return 0x11;return f==&playerField || f==&roomField || f==&roomSongMember || f==&replayField || f==&descMember || f==&chartMember || f==&extraMember || f==&turboMember?6:0x56;}
static Ref field_get_value_object(Ref f,Ref o){
    if(f==&skinInstance&&!o)return active==91?0:&skinManager;
    if(o==&replayScene && f==&playerField)return active==85?0:&playerType;
    if(o==&session && f==&roomField)return &roomData;
    if(o==&session && f==&roomSongMember)return &roomSongPanel;
    if(o==&resultScene && f==&replayField)return &replayType;
    if(f==&descMember && o==&sceneType)return &descType;
    if(f==&chartMember && o==&descType)return &mapType;
    if(f==&turboMember && o==&infoType)return turboEnabled?&turboType:0;
    return f;
}
static Ref object_get_class(Ref o){
    if(o==&skinManager||o==&skinType)return o;
    if(o==testPath)return &stringType;
    if(o==&judgeTime)return &intType;
    if(o==digestText)return &stringType;
    if(o==&rowList || o==&row)return o;
    if(o==&replayScene || o==&playerType)return o;
    if(o==&session || o==&roomData || o==&roomSongPanel || o==&resultScene || o==&replayType || o==&scoreType)return o;
    if(o==&hasFile)return &boolType;
    if(o==&points || o==&timestamp)return &uintType;
    if(o==&infoType)return o;
    if(o==&chosenMask)return &maskType;
    if(o==&audioSpeed)return &floatType;
    if(o==&visible || o==&rulePro)return &boolType;
    if(o==ex1 || o==ex2 || o==dirString || o==ex2+2)return &stringType;
    if(o==&sceneType || o==&descType || o==&mapType)return o;
    return &active;
}
static Ref object_unbox(Ref o){return o;}
static Ref runtime_invoke(Ref m,Ref obj,Ref *args,Ref *exc){
    if(m==&skinMethod && obj==&skinManager && args){
        if(active==92)*exc=&active;
        return *(int*)args[0]==keyEnum && *(int*)args[1]==4?&skinType:0;
    }
    if(m==&skinDir && obj==&skinType)return testPath;
    if(m==&judgeGetter && !obj && !args){judgeTime=active==83?300:7100;return &judgeTime;}
    if(m==&findMethod && args && args[0]==&playerType)return &playerType;
    if(m==&originalReplay && obj==&playerType)return &replayType;
    if(m==&getRows)return &rowList;
    if(m==&getLength)return &simOne;
    if(m==&getElement && *(int*)args[0]==0)return &row;
    if(m==&getTime)return &simTime;
    if(m==&findMethod && args && args[0]==&replayScene)return &replayScene;
    if(m==&sourceInfo && obj==&playerType)return &infoType;
    if(m==&originalReplay && obj==&infoType)return &replayType;
    if(m==&findMethod && args && (args[0]==&session || args[0]==&resultScene)) return args[0];
    if(m==&hashGetter){for(int i=0;i<32;i++)digestText[i]='a';return digestText;}
    if(m==&isLocal){hasFile=active==71;return &hasFile;}
    if(m==&scoreGetter)return &scoreType;
    if(m==&pointsGetter)return &points;
    if(m==&timeGetter)return &timestamp;
    if(m==&getLocal && !obj)return &infoType;
    if(m==&getRulePro)return &rulePro;
    if(m==&getRuleLevel)return obj==&infoType?&ruleLevel:&recordedLevel;
    if(m==&getMod && obj==&scoreType)return &recordedMask;
    if(m==&getMod && obj==&infoType)return &chosenMask;
    if(m==&getSpeed && obj==&infoType)return &audioSpeed;
    if(m==&findMethod && args && args[0]==&sceneType) return &sceneType;
    if(m==&shownMethod && obj==&sceneType){visible=active!=0;return &visible;}
    if(m==&descMethod && obj==&sceneType)return &descType;
    if(m==&selectionMethod && obj==&descType)return &mapType;
    if(m==&pathMethod && obj==&mapType)return active==99?0:(active==98?ex2:ex1);
    if(m==&dirMethod && obj==&mapType)return active==99?dirString:0;
    if(m==&nameMethod && obj==&mapType)return active==99?ex2+2:0;
    if(exceptionFlag || obj || args)*exc=&active;
    return &active;
}
ENTRY int fixture_case(int id){
    exceptionFlag=(id<0);
    active=id;
    return id;
}

#define DECLARE(ret,name,params)
#define BIND(ret,name,params)
static Ref class_from_name(Ref a,const char *ns,const char *name){
    if(equal(ns,"Malody.Play") && equal(name,"bmp"))return active==84?0:&playClock;
    if(equal(name,"SceneReplay"))return &replayScene;
    if(equal(name,"ChartPlayer"))return &playerType;
    if(a==&protocol && equal(name,"RoomInfo"))return &roomData;
    if(a==&protocol && equal(name,"ReplayFile"))return &replayType;
    if(a==&protocol && equal(name,"ScoreRecord"))return &scoreType;
    if(equal(name,"SceneRoom"))return &session;
    if(equal(name,"SceneResult"))return &resultScene;
    if(equal(name,"PanelRoomSong"))return &roomSongPanel;
    if(equal(name,"PanelTurbo"))return &turboPanel;
    if(a==&core && equal(name,"Object"))return &objType;
    if(equal(name,"SceneChart"))return &sceneType;
    if(equal(name,"PanelSongDesc"))return &descType;
    if(equal(name,"ItemChart"))return &itemType;
    return 0;
}
static const char *class_get_name(Ref cls){
    if(cls==&keyMode)return "PlayModeType";
    if(cls==&intType)return "Int32";
    if(cls==&uintType)return "UInt32";
    if(cls==&maskType)return "ModMask";
    if(cls==&floatType)return "Single";
    if(cls==&boolType)return "Boolean";
    if(cls==&stringType)return "String";
    return "Type";
}
static Ref class_get_methods(Ref cls,Ref *iter){
    if(*iter)return 0;
    *iter=cls;
    return cls==&descType?0:&findMethod;
}
static const char *method_get_name(Ref m){return m==&findMethod?"FindObjectOfType":"get_chart";}
static UInt method_get_param_count(Ref m){return m==&findMethod?1:0;}
static Ref method_get_param(Ref m,UInt idx){if(m==&skinMethod)return !idx?&keyMode:active==93?&stringType:&intType;return m==&getElement?&intType:&systemType;}
static Ref class_get_type(Ref t){return t;}
static Ref type_get_object(Ref t){return t;}
static int string_length(Ref s){return s==digestText?32:s==dirString?1:(s==ex2+2?4:6);}
static const unsigned short *string_chars(Ref s){return (const unsigned short*)s;}
