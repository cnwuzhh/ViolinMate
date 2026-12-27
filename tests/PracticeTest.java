package org.violinmate;
public class PracticeTest {
    public static void main(String[] args){
        Practice p=new Practice();
        assert !p.accept(69,69,0,0);
        assert !p.accept(69.4,69,0,190);
        assert !p.accept(69,69,0,200);
        assert p.accept(69.1,69,0,400);
        assert !p.accept(69,69,1,610);
        assert !p.accept(69,69,1,820);
        assert !p.accept(0,69,1,850);
        assert !p.accept(69,69,1,900);
        assert p.accept(69,69,1,1100);
        System.out.println("PracticeTest passed");
    }
}
