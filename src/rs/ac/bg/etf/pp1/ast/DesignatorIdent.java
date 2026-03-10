// generated with ast extension for cup
// version 0.8
// 10/2/2026 0:49:14


package rs.ac.bg.etf.pp1.ast;

public class DesignatorIdent extends Designator {

    private String I1;
    private DesignatorSuffixList DesignatorSuffixList;

    public DesignatorIdent (String I1, DesignatorSuffixList DesignatorSuffixList) {
        this.I1=I1;
        this.DesignatorSuffixList=DesignatorSuffixList;
        if(DesignatorSuffixList!=null) DesignatorSuffixList.setParent(this);
    }

    public String getI1() {
        return I1;
    }

    public void setI1(String I1) {
        this.I1=I1;
    }

    public DesignatorSuffixList getDesignatorSuffixList() {
        return DesignatorSuffixList;
    }

    public void setDesignatorSuffixList(DesignatorSuffixList DesignatorSuffixList) {
        this.DesignatorSuffixList=DesignatorSuffixList;
    }

    public void accept(Visitor visitor) {
        visitor.visit(this);
    }

    public void childrenAccept(Visitor visitor) {
        if(DesignatorSuffixList!=null) DesignatorSuffixList.accept(visitor);
    }

    public void traverseTopDown(Visitor visitor) {
        accept(visitor);
        if(DesignatorSuffixList!=null) DesignatorSuffixList.traverseTopDown(visitor);
    }

    public void traverseBottomUp(Visitor visitor) {
        if(DesignatorSuffixList!=null) DesignatorSuffixList.traverseBottomUp(visitor);
        accept(visitor);
    }

    public String toString(String tab) {
        StringBuffer buffer=new StringBuffer();
        buffer.append(tab);
        buffer.append("DesignatorIdent(\n");

        buffer.append(" "+tab+I1);
        buffer.append("\n");

        if(DesignatorSuffixList!=null)
            buffer.append(DesignatorSuffixList.toString("  "+tab));
        else
            buffer.append(tab+"  null");
        buffer.append("\n");

        buffer.append(tab);
        buffer.append(") [DesignatorIdent]");
        return buffer.toString();
    }
}
