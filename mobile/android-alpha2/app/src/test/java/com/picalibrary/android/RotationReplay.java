package com.picalibrary.android;

import java.util.*;

final class RotationReplay {
    static int replay(){
        Set<String> known=new HashSet<>(), seen=new HashSet<>(), reached=new HashSet<>(), previous=new HashSet<>();
        Map<String,Integer> clocks=new HashMap<>();
        List<ReaderRoundPlanner.Pick> supply=new ArrayList<>();
        for(int i=0;i<180;i++){
            String by="creator"+i;
            if(i<72)known.add(by);
            for(int n=0;n<(i<72?20:4);n++){
                String id=by+"-"+n;
                supply.add(new ReaderRoundPlanner.Pick(id,"upload:"+id,by,"pica",false,true,i<18?7:6,false,100-n,1-i*.0001,null));
            }
        }
        int top=0, overlap=0;
        for(int r=1;r<=10;r++){
            Set<String> now=new HashSet<>();
            List<List<ReaderRoundPlanner.Pick>> pages=ReaderRoundPlanner.plan(supply,known,Collections.emptySet(),seen,clocks,r);
            if(pages.size()!=6)throw new AssertionError("missing page");
            for(List<ReaderRoundPlanner.Pick> page:pages){
                int familiar=0;
                Set<String> authors=new HashSet<>();
                for(ReaderRoundPlanner.Pick p:page){
                    if(!seen.add(p.work)||!authors.add(p.author))throw new AssertionError("duplicate");
                    if(known.contains(p.author)){
                        familiar++;now.add(p.author);if(p.fit==7)top++;
                    }else if(clocks.getOrDefault(p.author,-10)>=r-2)throw new AssertionError("early return");
                    clocks.put(p.author,r);
                }
                if(page.size()!=12||familiar!=6)throw new AssertionError("balance");
            }
            reached.addAll(now);previous.retainAll(now);overlap+=previous.size();
            System.out.println("round="+r+" distinctKnown="+now.size()+" overlap="+previous.size());
            previous=now;
        }
        System.out.println("works="+seen.size()+" known="+reached.size()+" topSeats="+top+"/360 overlap="+overlap);
        return reached.size();
    }
    static int tailReplay(){return replaySupply(36,10);}
    static int shortageReplay(){
        int gaps=0;
        for(int fresh=0;fresh<36;fresh++)gaps+=replaySupply(fresh,2);
        return gaps;
    }
    private static int replaySupply(int fresh,int seeds){
        int familiarCount=72-fresh;
        int gaps=0;
        for(int seed=0;seed<=seeds;seed++)for(int doubles=0;doubles<=familiarCount/2;doubles++){
            Random random=new Random(seed*100+doubles);
            Set<String> known=new HashSet<>(),seen=new HashSet<>();
            Map<String,Integer> uses=new HashMap<>();
            List<ReaderRoundPlanner.Pick> supply=new ArrayList<>();
            for(int i=0;i<72;i++){
                boolean repeat=i>=familiarCount-2*doubles&&i<familiarCount;
                String by="artist"+(repeat?familiarCount-2*doubles+(i-familiarCount+2*doubles)/2:i);
                if(i<familiarCount)known.add(by);
                String id="title"+i;
                supply.add(new ReaderRoundPlanner.Pick(id,id,by,"pica",false,true,seed==0?(repeat?4:6):1+random.nextInt(9),false,10,seed==0?1-i*.001:random.nextDouble(),null));
            }
            if(seed!=0)Collections.shuffle(supply,random);
            List<List<ReaderRoundPlanner.Pick>> pages=ReaderRoundPlanner.plan(supply,known,Collections.emptySet(),Collections.emptySet(),Collections.emptyMap(),1);
            List<Integer> sizes=new ArrayList<>();
            int remainingFresh=fresh;
            for(List<ReaderRoundPlanner.Pick> page:pages){
                sizes.add(page.size());Set<String> authors=new HashSet<>();
                int familiar=0;
                for(ReaderRoundPlanner.Pick p:page){
                    if(!seen.add(p.work)||!authors.add(p.author))throw new AssertionError("duplicate");
                    boolean old=known.contains(p.author);
                    if(old)familiar++;
                    if(uses.merge(p.author,1,Integer::sum)>(old?2:1))throw new AssertionError("cap");
                }
                int actualFresh=page.size()-familiar;
                if(page.size()>12||((sizes.size()<=4||fresh==36)&&actualFresh!=Math.min(6,remainingFresh)))
                    throw new AssertionError("balance");
                remainingFresh-=actualFresh;
            }
            if(seen.size()!=72)gaps++;
            if(seed==0&&doubles==3&&(fresh==12||fresh==36))System.out.println("fresh="+fresh+" double="+doubles+" pages="+sizes);
        }
        return gaps;
    }
    public static void main(String[] args){replay();System.out.println("imbalanced="+tailReplay()+"/209");System.out.println("shortageGaps="+shortageReplay());}
}
