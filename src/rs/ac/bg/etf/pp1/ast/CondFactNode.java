// generated with ast extension for cup
// version 0.8
// 10/2/2026 0:49:14


package rs.ac.bg.etf.pp1.ast;

public class CondFactNode extends CondFact {

    private RelExpr RelExpr;
    private CondFactRelopOpt CondFactRelopOpt;

    public CondFactNode (RelExpr RelExpr, CondFactRelopOpt CondFactRelopOpt) {
        this.RelExpr=RelExpr;
        if(RelExpr!=null) RelExpr.setParent(this);
        this.CondFactRelopOpt=CondFactRelopOpt;
        if(CondFactRelopOpt!=null) CondFactRelopOpt.setParent(this);
    }

    public RelExpr getRelExpr() {
        return RelExpr;
    }

    public void setRelExpr(RelExpr RelExpr) {
        this.RelExpr=RelExpr;
    }

    public CondFactRelopOpt getCondFactRelopOpt() {
        return CondFactRelopOpt;
    }

    public void setCondFactRelopOpt(CondFactRelopOpt CondFactRelopOpt) {
        this.CondFactRelopOpt=CondFactRelopOpt;
    }

    public void accept(Visitor visitor) {
        visitor.visit(this);
    }

    public void childrenAccept(Visitor visitor) {
        if(RelExpr!=null) RelExpr.accept(visitor);
        if(CondFactRelopOpt!=null) CondFactRelopOpt.accept(visitor);
    }

    public void traverseTopDown(Visitor visitor) {
        accept(visitor);
        if(RelExpr!=null) RelExpr.traverseTopDown(visitor);
        if(CondFactRelopOpt!=null) CondFactRelopOpt.traverseTopDown(visitor);
    }

    public void traverseBottomUp(Visitor visitor) {
        if(RelExpr!=null) RelExpr.traverseBottomUp(visitor);
        if(CondFactRelopOpt!=null) CondFactRelopOpt.traverseBottomUp(visitor);
        accept(visitor);
    }

    public String toString(String tab) {
        StringBuffer buffer=new StringBuffer();
        buffer.append(tab);
        buffer.append("CondFactNode(\n");

        if(RelExpr!=null)
            buffer.append(RelExpr.toString("  "+tab));
        else
            buffer.append(tab+"  null");
        buffer.append("\n");

        if(CondFactRelopOpt!=null)
            buffer.append(CondFactRelopOpt.toString("  "+tab));
        else
            buffer.append(tab+"  null");
        buffer.append("\n");

        buffer.append(tab);
        buffer.append(") [CondFactNode]");
        return buffer.toString();
    }
}
