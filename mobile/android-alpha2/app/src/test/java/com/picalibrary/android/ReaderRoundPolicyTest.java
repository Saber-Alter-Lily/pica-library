package com.picalibrary.android;
import org.junit.Test;
public class ReaderRoundPolicyTest {
    @Test public void returningStarsCannotMonopolizeEqualMatches(){
        java.util.List<ReaderRoundPlanner.Pick> supply=new java.util.ArrayList<>();
        java.util.Map<String,Integer> clock=new java.util.HashMap<>();
        java.util.Set<String> known=new java.util.HashSet<>();
        for(int i=0;i<108;i++){
            String by="author"+i;
            if(i<36)known.add(by);else if(i<72)clock.put(by,1);
            supply.add(new ReaderRoundPlanner.Pick(by,by,by,"pica",false,false,4,false,0,200-i,null));
        }
        for(int r:new int[]{3,4}){
            java.util.List<java.util.List<ReaderRoundPlanner.Pick>> pages=ReaderRoundPlanner.plan(supply,known,
                java.util.Collections.emptySet(),java.util.Collections.emptySet(),clock,r);
            org.junit.Assert.assertEquals(6,pages.size());
            for(java.util.List<ReaderRoundPlanner.Pick> page:pages){
                org.junit.Assert.assertEquals(12,page.size());
                org.junit.Assert.assertEquals(r==3?0:3,page.stream().filter(p->clock.containsKey(p.author)).count());
            }
        }
    }
    @Test public void readerInterviewScenarios(){ReaderRoundExamples.main(new String[0]);}
    @Test public void tenRoundsReachNearMatches(){org.junit.Assert.assertEquals(72,RotationReplay.replay());}
    @Test public void reserveSixAuthorsForTheLastPage(){org.junit.Assert.assertEquals(0,RotationReplay.tailReplay());}
    @Test public void fillTailWhenNewAuthorsRunOut(){org.junit.Assert.assertEquals(0,RotationReplay.shortageReplay());}
    @Test public void rotationCannotOverrideIntentOrClearFit(){
        preferred(7,5,false,false);
        preferred(1,0,false,false);
        preferred(2,8,true,false);
        preferred(2,8,false,true);
    }
    private static void preferred(int high,int other,boolean target,boolean focus){
        ReaderRoundPlanner.Pick recent=new ReaderRoundPlanner.Pick("x","x","recent","pica",target,focus,high,false,0,0,null);
        ReaderRoundPlanner.Pick rested=new ReaderRoundPlanner.Pick("y","y","rested","pica",false,false,other,false,0,1,null);
        org.junit.Assert.assertSame(recent,ReaderRoundPlanner.plan(java.util.Arrays.asList(rested,recent),
            new java.util.HashSet<>(java.util.Arrays.asList("recent","rested")),java.util.Collections.emptySet(),
            java.util.Collections.emptySet(),java.util.Collections.singletonMap("recent",4),5).get(0).get(0));
    }
}
