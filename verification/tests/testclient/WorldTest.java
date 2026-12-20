package twprobe;
import net.minecraft.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.*;
import static twprobe.Probe.*;

public final class WorldTest {
    private static int step,elapsed,there;
    private static boolean launched,modern;
    private static class_310 mc;
    private static class_746 player;
    private static volatile Throwable serverError;
    private static double floor;
    private static long opened;
    private static boolean worn,gliding;
    static void begin(class_310 client)throws Exception{
        mc=client;
        check(client.field_1755 instanceof class_442,"expected demo title");
        client.field_1690.field_1837=false;
        Method play=class_442.class.getDeclaredMethod("method_19858",boolean.class,class_4185.class);
        play.setAccessible(true);
        launched=true;
        opened=System.currentTimeMillis();
        print("WORLD start isolated Demo_World");
        play.invoke(client.field_1755,false,null);
    }
    static boolean started(){return launched;}
    static void inServer(Consumer<class_3222> test){
        var server=mc.method_1576();
        server.execute(()->{try{
            var players=server.method_3760().method_14571();
            check(players.size()==1,"single demo user");
            test.accept(players.get(0));
        }catch(Throwable t){serverError=t;}});
    }
    static Object config(String section,String key)throws Exception{
        return cls("config."+section).getField(key).get(null);
    }
    static void flip(String key,boolean flag)throws Exception{call(config("FeatureToggle",key),"setBooleanValue",flag);}
    static void fc(String args){
        String cmd="#fc"+(args.isEmpty()?"":" "+args);
        boolean ok=new class_408("").method_44056(cmd,false);
        check(ok,"chat did not consume "+cmd);
        print("CHAT "+cmd);
    }
    static void camera()throws Exception{
        var manager=cls("data.CameraPresetManager").getMethod("getInstance").invoke(null);
        check(mc.method_1560()==player,"initial camera");
        fc("");
        check(cls("util.CameraEntity").isInstance(mc.method_1560()),"camera not attached");
        fc("add ProbeTest");
        check((Boolean)call(manager,"hasId",1),"preset #1 was not added");
        fc("rename 1 Renamed");
        check("Renamed".equals(call(call(manager,"get",1),"getName")),"rename");
        fc("set 1");fc("list");fc("recall 1");fc("cycle");
        check(cls("util.CameraEntity").isInstance(mc.method_1560()),"preset did not preserve camera");
        fc("del 1");
        check((Boolean)call(manager,"isEmpty"),"delete");
        fc("add Again");fc("del_all");
        check((Boolean)call(manager,"isEmpty"),"delete all");
        fc("help");
        fc("");
        check(mc.method_1560()==player,"restore camera");
        print("BEHAVIOR CAMERA_OK chat control, preset add/rename/delete/clear and active camera restoration");
    }
    static void selection()throws Exception{
        Class<?> renderer=cls("tweaks.RenderTweaks");
        var look=renderer.getField("posLookingAt");
        var select=renderer.getMethod("select",boolean.class);
        var contains=renderer.getMethod("isInSelection",class_2338.class);
        var start=player.method_24515().method_10086(3);
        var end=start.method_10069(1,1,1);
        look.set(null,end);select.invoke(null,false);look.set(null,start);select.invoke(null,true);
        check((Boolean)contains.invoke(null,start) && (Boolean)contains.invoke(null,end) && !(Boolean)contains.invoke(null,start.method_10074()),"selection bounds");
        Object setting=config("Configs$Lists","SELECTIVE_BLOCKS_LIST_TYPE");
        Object type=call(setting,"getOptionListValue");
        Object all=config("Configs$Generic","AREA_SELECTION_USE_ALL");
        Object before=call(all,"getBooleanValue");
        try{
            call(all,"setBooleanValue",true);
            for(String name:new String[]{"BLACKLIST","WHITELIST"}){
                call(setting,"setOptionListValue",type.getClass().getField(name).get(null));
                Field selected=renderer.getDeclaredField("SELECTIVE_"+name);selected.setAccessible(true);
                Map<?,?> list=(Map<?,?>)selected.get(null);
                int size=list.size();
                renderer.getMethod("addSelectionToList").invoke(null);
                check(list.size()==size+8 && list.containsKey(start.method_10063()) && list.containsKey(end.method_10063()),"add 2x2x2 "+name+" count="+list.size());
                if (name.equals("BLACKLIST")) {
                    try{outline(renderer);}catch(Throwable t){failure("outline",t);}
                    var previous = mc.field_1687.method_8320(start);
                    var marker = class_2246.field_10201.method_9564();
                    mc.field_1687.method_8501(start,marker);
                    check(mc.field_1687.method_8320(start)==marker,"marker not placed");
                    flip("TWEAK_SELECTIVE_BLOCKS_RENDERING",true);
                    renderer.getMethod("reloadSelectiveInternal").invoke(null);
                    check(mc.field_1687.method_8320(start).method_26215(),"hidden marker should be air");
                    var hidden=(class_1937)renderer.getMethod("getFakeWorld").invoke(null);
                    check(hidden.method_8320(start)==marker,"hidden block cache");
                    var noHit=config("Configs$Generic","SELECTIVE_BLOCKS_NO_HIT");
                    float oldPitch=player.method_36455();
                    player.method_36457(-90f);
                    try {
                        call(noHit,"setBooleanValue",false);
                        mc.field_1773.method_3190(1f);
                        check(mc.field_1765 instanceof class_3965 hit && hit.method_17777().equals(start),"hidden marker target");
                        call(noHit,"setBooleanValue",true);
                        mc.field_1773.method_3190(1f);
                        check(!(mc.field_1765 instanceof class_3965 hit && hit.method_17777().equals(start)),"hidden marker should not be targeted");
                        print("BEHAVIOR SELECTIVE_HIT_OK targetable on request, invisible to selection by default");
                    } finally {
                        player.method_36457(oldPitch);call(noHit,"setBooleanValue",true);
                        flip("TWEAK_SELECTIVE_BLOCKS_RENDERING",false);
                        renderer.getMethod("reloadSelectiveInternal").invoke(null);
                        check(mc.field_1687.method_8320(start)==marker,"restore marker");
                        mc.field_1687.method_8501(start,previous);
                        print("BEHAVIOR HIDE_RESTORE_OK nonzero vertical section marker="+start);
                    }
                }
                renderer.getMethod("removeSelectionFromList").invoke(null);
                check(list.size()==size,"remove "+name);
                print("BEHAVIOR SELECTION_"+name+"_OK 2x2x2 reversed bounds, 8 added and removed");
            }
        }finally{
            call(setting,"setOptionListValue",type);call(all,"setBooleanValue",before);
        }
    }
    static void skyFog()throws Exception{
        var camera=mc.field_1773.method_19418();
        flip("TWEAK_MATCHING_SKY_FOG",true);
        try{
            class_758.method_3210(camera,0.5f,mc.field_1687,8,0f);
            var sky=mc.field_1687.method_23777(camera.method_19326(),0.5f);
            int i=0;
            for(String f:new String[]{"field_4034","field_4033","field_4032"}){
                var field=class_758.class.getDeclaredField(f);field.setAccessible(true);
                double value=field.getFloat(null);
                double expected=new double[]{sky.field_1352,sky.field_1351,sky.field_1350}[i++];
                check(Math.abs(value-expected)<0.00001,"fog channel "+f+" "+value+" vs "+expected);
            }
            print("BEHAVIOR SKY_FOG_OK renderer RGB matches overworld sky at current camera");
        }finally{flip("TWEAK_MATCHING_SKY_FOG",false);}
    }
    static void outline(Class<?> renderer)throws Exception{
        var method=renderer.getMethod("render",org.joml.Matrix4f.class,org.joml.Matrix4f.class,class_3695.class);
        int query=org.lwjgl.opengl.GL15.glGenQueries();
        try{
            for(boolean on:new boolean[]{false,true}){
                flip("TWEAK_SELECTIVE_BLOCKS_RENDER_OUTLINE",on);
                org.lwjgl.opengl.GL15.glBeginQuery(org.lwjgl.opengl.GL30.GL_PRIMITIVES_GENERATED,query);
                try{method.invoke(null,new org.joml.Matrix4f(),new org.joml.Matrix4f(),mc.method_16011());}
                finally{org.lwjgl.opengl.GL15.glEndQuery(org.lwjgl.opengl.GL30.GL_PRIMITIVES_GENERATED);}
                int lines=org.lwjgl.opengl.GL15.glGetQueryObjecti(query,org.lwjgl.opengl.GL15.GL_QUERY_RESULT);
                check(on?lines>=96:lines==0,"outline primitive count "+lines+" on="+on);
                if(on)print("BEHAVIOR OUTLINE_OK 8 listed blocks, generated primitives 0 -> "+lines);
            }
        }finally{
            flip("TWEAK_SELECTIVE_BLOCKS_RENDER_OUTLINE",false);
            org.lwjgl.opengl.GL15.glDeleteQueries(query);
        }
    }
    static void entityReach()throws Exception{
        var world=mc.field_1687;
        var target=new class_1531(world,player.method_23317(),player.method_23318()+6,player.method_23321());
        var base=player.method_24515();float pitch=player.method_36455();
        var previous=new class_2680[7];
        for(int i=0;i<7;i++){var p=base.method_10086(2+i);previous[i]=world.method_8320(p);world.method_8501(p,class_2246.field_10124.method_9564());}
        Object opt=config("Configs$Generic","ENTITY_REACH_DISTANCE");
        double old=(Double)call(opt,"getDoubleValue");
        world.method_53875(target);
        try{
            player.method_36457(-90f);
            flip("TWEAK_ENTITY_REACH_OVERRIDE",false);
            mc.field_1773.method_3190(1f);
            check(mc.field_1692!=target,"out of vanilla range");
            call(opt,"setDoubleValue",7.5d);flip("TWEAK_ENTITY_REACH_OVERRIDE",true);
            mc.field_1773.method_3190(1f);
            check(mc.field_1692==target,"extended entity target");
            world.method_8501(base.method_10086(3),class_2246.field_10340.method_9564());
            mc.field_1773.method_3190(1f);
            check(mc.field_1692!=target&&mc.field_1765 instanceof class_3965 hit && hit.method_17777().equals(base.method_10086(3)),"solid occlusion");
            print("BEHAVIOR ENTITY_REACH_OK distant armor stand out of range -> targeted at 7.5 -> blocked by stone");
        }finally{
            world.method_2945(target.method_5628(),class_1297.class_5529.field_26999);
            flip("TWEAK_ENTITY_REACH_OVERRIDE",false);call(opt,"setDoubleValue",old);player.method_36457(pitch);
            for(int i=0;i<7;i++)world.method_8501(base.method_10086(2+i),previous[i]);
        }
    }
    static void breakReplace()throws Exception{
        var world=mc.field_1687;var pos=player.method_24515().method_10086(3);
        var before=world.method_8320(pos);var hand=player.method_6047();
        try{
            player.method_6122(class_1268.field_5808,new class_1799(class_2246.field_10340,4));
            world.method_8501(pos,class_2246.field_10336.method_9564());
            flip("TWEAK_BREAK_REPLACE",true);
            check(mc.field_1761.method_2910(pos,class_2350.field_11036),"attack failed");
            check(world.method_8320(pos)==class_2246.field_10340.method_9564(),"replace result "+world.method_8320(pos));
            print("BEHAVIOR BREAK_REPLACE_OK client instant break torch -> stone from main hand");
        }finally{
            flip("TWEAK_BREAK_REPLACE",false);world.method_8501(pos,before);player.method_6122(class_1268.field_5808,hand);
        }
    }
    static void structure()throws Exception{
        var structure=new class_2633(player.method_24515(),class_2246.field_10465.method_9564());
        var tag=new class_2487();
        tag.method_10569("posX",-155);tag.method_10569("posY",154);tag.method_10569("posZ",49);
        tag.method_10569("sizeX",157);tag.method_10569("sizeY",-1);tag.method_10569("sizeZ",53);
        Object opt=config("Configs$Generic","STRUCTURE_BLOCK_MAX_SIZE");
        int old=(Integer)call(opt,"getIntegerValue");
        boolean enabled=(Boolean)call(config("FeatureToggle","TWEAK_STRUCTURE_BLOCK_LIMIT"),"getBooleanValue");
        try{
            flip("TWEAK_STRUCTURE_BLOCK_LIMIT",false);
            structure.method_11014(tag);
            int baseline=structure.method_11349().method_10263();
            check(baseline==48,"baseline size="+baseline);
            call(opt,"setIntegerValue",90);
            flip("TWEAK_STRUCTURE_BLOCK_LIMIT",true);
            structure.method_11014(tag);
            var offset=structure.method_11359();var size=structure.method_11349();
            check(offset.method_10263()==-90&&offset.method_10264()==90&&offset.method_10260()==49,"offset "+offset);
            check(size.method_10263()==90&&size.method_10264()==0&&size.method_10260()==53,"size "+size);
            flip("TWEAK_STRUCTURE_BLOCK_LIMIT",false);structure.method_11014(tag);
            check(structure.method_11349().method_10263()==baseline,"restore structure size");
            print("BEHAVIOR STRUCTURE_OK NBT clamp 48 -> 90 -> 48, offsets -90/+90, zero floor for size");
        }finally{call(opt,"setIntegerValue",old);flip("TWEAK_STRUCTURE_BLOCK_LIMIT",enabled);}
    }
    static void scaffold()throws Exception{
        var method=cls("tweaks.PlacementTweaks").getDeclaredMethod("getScaffoldPlacePosition",class_2338.class,class_2350.class,class_1937.class,class_1799.class,class_1657.class);
        method.setAccessible(true);
        var world=mc.field_1687;var start=player.method_24515().method_10086(2);
        var b=start.method_10086(1);var c=start.method_10086(2);
        var first=world.method_8320(b);var second=world.method_8320(c);
        var stack=new class_1799(class_2246.field_10340);
        var setting=config("Configs$Generic","SCAFFOLD_PLACE_DISTANCE");
        int distance=(Integer)call(setting,"getIntegerValue");
        try{
            call(setting,"setIntegerValue",4);
            world.method_8501(b,class_2246.field_10340.method_9564());world.method_8501(c,class_2246.field_10124.method_9564());
            check(c.equals(method.invoke(null,start,class_2350.field_11036,world,stack,player)),"scaffold endpoint");
            world.method_8501(c,class_2246.field_10201.method_9564());
            check(method.invoke(null,start,class_2350.field_11036,world,stack,player)==null,"scaffold blocked");
            check(method.invoke(null,start,null,world,stack,player)==null,"scaffold null direction");
            print("BEHAVIOR SCAFFOLD_OK continues over matching blocks, stops at obstruction or missing direction");
        }finally{world.method_8501(b,first);world.method_8501(c,second);call(setting,"setIntegerValue",distance);}
    }
    static void itemChecks()throws Exception{
        var shulker=new class_1799(class_1802.field_8545);
        int baseline=shulker.method_7914();
        flip("TWEAK_SHULKERBOX_STACKING",true);
        int max=shulker.method_7914();
        check(max>baseline,"empty box limit "+max);
        var stack=new class_1799(class_1802.field_20391);
        var inside=stack.method_7953(new class_2487());inside.method_10567("Slot",(byte)0);
        class_2499 lst=new class_2499();lst.add(inside);
        var contents=new class_2487();contents.method_10566("Items",lst);
        shulker.method_7948().method_10566("BlockEntityTag",contents);
        check(shulker.method_7914()==baseline,"nonempty shulker");
        flip("TWEAK_SHULKERBOX_STACKING",false);
        print("BEHAVIOR SHULKER_OK empty="+max+" nonempty="+baseline);
        if(!modern)return;
        var bundle=new class_1799(class_1802.field_27023);
        bundle.method_7948().method_10566("Items",lst);
        flip("TWEAK_BUNDLE_DISPLAY",false);
        check(bundle.method_32347().isPresent(),"vanilla bundle tooltip");
        var shift=config("Configs$Generic","BUNDLE_DISPLAY_REQUIRE_SHIFT");
        call(shift,"setBooleanValue",false);flip("TWEAK_BUNDLE_DISPLAY",true);
        check(bundle.method_32347().isEmpty(),"suppressed tooltip");
        check((Boolean)cls("util.BundlePreview").getMethod("bundleHasItems",class_1799.class).invoke(null,bundle),"bundle NBT");
        flip("TWEAK_BUNDLE_DISPLAY",false);call(shift,"setBooleanValue",true);
        print("BEHAVIOR BUNDLE_OK nonempty NBT recognized, vanilla tooltip present/off");
    }
    static void give(){
        inServer(p->{
            class_1661 inv=p.method_31548();
            inv.method_5447(38,new class_1799(class_1802.field_8058));
            var poor=new class_1799(class_1802.field_8833);poor.method_7974(428);poor.method_7978(class_1893.field_9119,3);
            var strong=new class_1799(class_1802.field_8833);strong.method_7974(50);strong.method_7978(class_1893.field_9119,2);
            inv.method_5447(9,poor);inv.method_5447(10,new class_1799(class_1802.field_8833));
            inv.method_5447(11,strong);inv.method_5447(12,new class_1799(class_1802.field_22028));
        });
    }
    static void proceed(){step++;elapsed=0;}
    static void poll()throws Exception{
        if(System.currentTimeMillis()-opened>195000L)throw new AssertionError("world play timeout step "+step);
        if(serverError!=null)throw new AssertionError("demo server",serverError);
        if(mc.field_1687==null || mc.field_1724==null || mc.method_1576()==null)return;
        player=mc.field_1724;
        if(++there<55)return;
        if(mc.field_1755!=null){mc.method_1507(null);return;}
        if(++elapsed>430)throw new AssertionError("phase timeout "+step);
        var chest=player.method_6118(class_1304.field_6174);
        switch(step){
        case 0:
            if(!player.method_24828())return;
            print("WORLD joined "+player.method_24515());
            try{config("FeatureToggle","TWEAK_AUTO_SWITCH_ELYTRA");modern=true;}catch(NoSuchFieldException e){modern=false;}
            try{itemChecks();}catch(Throwable t){failure("items",t);}
            if(modern){
                try{
                    Object blockDistance=config("Configs$Generic","BLOCK_REACH_DISTANCE");
                    Object orig=call(blockDistance,"getDoubleValue");
                    call(blockDistance,"setDoubleValue",7.5d);flip("TWEAK_BLOCK_REACH_OVERRIDE",true);
                    check(mc.field_1761.method_2904()==7.5f,"override reach");
                    flip("TWEAK_BLOCK_REACH_OVERRIDE",false);call(blockDistance,"setDoubleValue",orig);
                    check(mc.field_1761.method_2904()==4.5f,"restore reach");
                    print("BEHAVIOR BLOCK_REACH_OK 4.5 -> 7.5 -> 4.5");
                }catch(Throwable t){failure("block reach",t);}
                try{skyFog();}catch(Throwable t){failure("sky fog",t);}
                try{entityReach();}catch(Throwable t){failure("entity reach",t);}
                try{breakReplace();}catch(Throwable t){failure("break replace",t);}
                try{structure();}catch(Throwable t){failure("structure",t);}
                try{scaffold();}catch(Throwable t){failure("scaffold",t);}
                try{selection();}catch(Throwable t){failure("selection",t);}
                try{camera();}catch(Throwable t){failure("camera",t);flip("TWEAK_FREE_CAMERA",false);}
            }else print("WORLD baseline original, skipping newer checks");
            give();proceed();return;
        case 1:
            if(!chest.method_31574(class_1802.field_8058) || player.method_31548().method_5438(11).method_7919()!=50)return;
            floor=player.method_23318();
            if(modern)flip("TWEAK_AUTO_SWITCH_ELYTRA",true);
            else {
                cls("util.InventoryUtils").getMethod("swapElytraWithChestPlate",class_1657.class).invoke(null,player);
                check(player.method_6118(class_1304.field_6174).method_31574(class_1802.field_8833),"manual elytra equip");
                print("BEHAVIOR BASELINE_MANUAL_ELYTRA_OK");
                step=5;elapsed=0;return;
            }
            inServer(p->p.method_5859(p.method_23317(),p.method_23318()+8,p.method_23321()));
            proceed();return;
        case 2:
            if(player.method_23318()<floor+4 || player.method_24828())return;
            player.method_36457(70F);
            mc.field_1690.field_1903.method_23481(true);
            proceed();return;
        case 3:
            mc.field_1690.field_1903.method_23481(false);
            if(chest.method_31574(class_1802.field_8833)){
                if(!worn) {
                    check(chest.method_7919()==50 || chest.method_7919()==51,"initial durability "+chest.method_7919());
                    print("BEHAVIOR ELYTRA_SELECTED initial damage="+chest.method_7919());
                }
                worn=true;
            }
            if(player.method_6128())gliding=true;
            if(!player.method_24828() || elapsed<6)return;
            check(worn && gliding,"automatic equip and flight worn="+worn+" flying="+gliding);
            print("BEHAVIOR AUTO_ELYTRA_OK airborne jump selected Unbreaking II damage 50 over near-broken III and unenchanted elytra");
            proceed();return;
        case 4:
            if(!chest.method_31574(class_1802.field_8058))return;
            print("BEHAVIOR AUTO_RESTORE_OK original diamond chestplate restored on landing despite netherite alternative");
            flip("TWEAK_AUTO_SWITCH_ELYTRA",false);
            var swap=cls("util.InventoryUtils").getMethod("swapElytraAndChestPlate",class_1657.class);
            swap.invoke(null,player);
            check(player.method_6118(class_1304.field_6174).method_31574(class_1802.field_8833),"manual elytra");
            swap.invoke(null,player);
            check(player.method_6118(class_1304.field_6174).method_31574(class_1802.field_22028),"manual netherite");
            print("BEHAVIOR MANUAL_ARMOR_OK netherite priority");
            proceed();return;
        case 5:
            if(elapsed<15)return;
            print("WORLD finished");exit(mc);
        }
    }
}
