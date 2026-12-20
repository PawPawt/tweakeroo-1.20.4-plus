package twprobe;
import java.lang.reflect.*;
import java.util.*;
import java.nio.file.*;
import net.minecraft.class_310;
import net.minecraft.class_437;
import net.fabricmc.loader.api.FabricLoader;
import com.google.gson.*;
import org.lwjgl.glfw.GLFW;


public class Probe {
    static int wait=0,ticks=0,phase=0,fail=0;
    static boolean stopped=false;
    static Class<?> gui;
    static Object[] tabs;
    static Field activeTab;
    static class_437 home;
    static Class<?> cls(String key) throws Exception{return Class.forName("fi.dy.masa.tweakeroo."+key);}
    static Object call(Object obj,String name,Object...args)throws Exception{
        for(Method m:obj.getClass().getMethods())if(m.getName().equals(name)&&m.getParameterTypes().length==args.length)return m.invoke(obj,args);
        throw new NoSuchMethodException(obj.getClass()+"::"+name);
    }
    static void print(String s){System.out.println("TWPROBE "+s);}
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static void failure(String msg,Throwable t){print("FAIL "+msg+" "+t);t.printStackTrace();fail++;}
    static void exit(class_310 client){
       print((fail==0?"PASS":"FAILED")+" failures="+fail);stopped=true;client.method_1592();
    }
    static void checkToggles(String name,String field) throws Exception {
        Collection<?> list=(Collection<?>)cls(name).getField(field).get(null);
        int ok=0;
        ArrayList<String> visited=new ArrayList<>();
        for(Object entry:list){
            String label=(String)call(entry,"getName");
            boolean before=(Boolean)call(entry,"getBooleanValue");
            try {
                call(entry,"setBooleanValue",!before);
                check((Boolean)call(entry,"getBooleanValue")!=before,label+" flip");
                call(entry,"setBooleanValue",before);
                check((Boolean)call(entry,"getBooleanValue")==before,label+" restore");
                check(call(entry,"getKeybind")!=null,label+" keybind");
                ok++;visited.add(label);
            } catch(Throwable t){failure("toggle "+label,t);}
            finally{if((Boolean)call(entry,"getBooleanValue")!=before)call(entry,"setBooleanValue",before);}
        }
        print("TOGGLES "+name+" "+ok+"/"+list.size()+" "+String.join(",",visited));
    }
    static void testAll() throws Exception {
        for(String mod:List.of("minecraft","fabricloader","tweakeroo","malilib","fabric-api","modmenu"))
            FabricLoader.getInstance().getModContainer(mod).ifPresent(m->print("MOD "+mod+" "+m.getMetadata().getVersion().getFriendlyString()));
        long win=GLFW.glfwGetCurrentContext();
        check(win!=0 && GLFW.glfwGetWindowAttrib(win,GLFW.GLFW_VISIBLE)==GLFW.GLFW_FALSE,"GLFW visibility");
        print("HIDDEN true");
        int n=0;
        for(String s: Files.readAllLines(Path.of("targets.txt"))){
            if(s.isBlank())continue;
            try{Class.forName(s,false,Probe.class.getClassLoader()); n++;}
            catch(Throwable t){failure("load "+s,t);}
        }
        print("MIXIN_TARGETS_LOADED "+n);
        Class<?> cfg=cls("config.Configs");
        cfg.getMethod("saveToFile").invoke(null);
        Path source=Path.of("config/tweakeroo.json");
        String first=Files.readString(source);
        Files.writeString(Path.of("initial.json"),first);
        JsonObject root=JsonParser.parseString(first).getAsJsonObject();
        for(Map.Entry<String,JsonElement> section:root.entrySet()){
            if(section.getValue().isJsonObject())print("CONFIG "+section.getKey()+" "+section.getValue().getAsJsonObject().size());
        }
        checkToggles("config.FeatureToggle","VALUES");
        checkToggles("config.Configs$Disable","OPTIONS");
        Collection<?> hotkeys=(Collection<?>)cls("config.Hotkeys").getField("HOTKEY_LIST").get(null);
        int count=0; List<String> seen=new ArrayList<>();
        for(Object key:hotkeys){
            String name=(String)call(key,"getName");
            try{check(call(key,"getKeybind")!=null,"null"); count++; seen.add(name);}
            catch(Throwable t){failure("hotkey "+name,t);}
        }
        print("HOTKEY_BINDINGS "+count+"/"+hotkeys.size()+" "+String.join(",",seen));
        cfg.getMethod("loadFromFile").invoke(null);
        cfg.getMethod("saveToFile").invoke(null);
        JsonObject after=JsonParser.parseString(Files.readString(source)).getAsJsonObject();
        if(!after.equals(root)){
            for(var kv:root.entrySet())if(!kv.getValue().equals(after.get(kv.getKey())))print("DIFF_SECTION "+kv.getKey());
            failure("roundtrip",new AssertionError("load/save mismatch"));
        }else print("CONFIG_ROUNDTRIP OK");
        gui=cls("gui.GuiConfigs");
        activeTab=gui.getDeclaredField("tab");
        activeTab.setAccessible(true);
        tabs=activeTab.getType().getEnumConstants();
    }
    public static void poll(class_310 client){
        if(stopped)return;
        try{
            if(WorldTest.started()){WorldTest.poll();return;}
            if(++ticks>2000){throw new AssertionError("no ready screen in 2000 ticks");}
            if(client.method_18506()!=null || client.field_1755==null)return;
            if(++wait<8)return;
            wait=0;
            if(phase==0) {
                home=client.field_1755;
                print("SCREEN "+home.getClass().getName());
                testAll();
                phase++;
            }
            if(phase<=tabs.length) {
                Object tab=tabs[phase-1];
                activeTab.set(null,tab);
                class_437 screen=(class_437)gui.getConstructor().newInstance();
                client.method_1507(screen);
                int size=((Collection<?>)call(screen,"getConfigs")).size();
                check(size>0,"empty tab "+tab);
                print("GUI "+tab+" "+size);
                phase++;
            } else if(phase==tabs.length+1){
                client.method_1507(home);phase++;
            } else if(Boolean.getBoolean("twprobe.world")){WorldTest.begin(client);} else {exit(client);}
        }catch(Throwable t){ failure("probe",t);exit(client); }
    }
}
