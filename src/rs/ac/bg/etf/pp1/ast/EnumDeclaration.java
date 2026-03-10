// generated with ast extension for cup
// version 0.8
// 10/2/2026 0:49:14


package rs.ac.bg.etf.pp1.ast;

public class EnumDeclaration extends EnumDecl {

    private String I1;
    private EnumItem EnumItem;
    private EnumItemList EnumItemList;

    public EnumDeclaration (String I1, EnumItem EnumItem, EnumItemList EnumItemList) {
        this.I1=I1;
        this.EnumItem=EnumItem;
        if(EnumItem!=null) EnumItem.setParent(this);
        this.EnumItemList=EnumItemList;
        if(EnumItemList!=null) EnumItemList.setParent(this);
    }

    public String getI1() {
        return I1;
    }

    public void setI1(String I1) {
        this.I1=I1;
    }

    public EnumItem getEnumItem() {
        return EnumItem;
    }

    public void setEnumItem(EnumItem EnumItem) {
        this.EnumItem=EnumItem;
    }

    public EnumItemList getEnumItemList() {
        return EnumItemList;
    }

    public void setEnumItemList(EnumItemList EnumItemList) {
        this.EnumItemList=EnumItemList;
    }

    public void accept(Visitor visitor) {
        visitor.visit(this);
    }

    public void childrenAccept(Visitor visitor) {
        if(EnumItem!=null) EnumItem.accept(visitor);
        if(EnumItemList!=null) EnumItemList.accept(visitor);
    }

    public void traverseTopDown(Visitor visitor) {
        accept(visitor);
        if(EnumItem!=null) EnumItem.traverseTopDown(visitor);
        if(EnumItemList!=null) EnumItemList.traverseTopDown(visitor);
    }

    public void traverseBottomUp(Visitor visitor) {
        if(EnumItem!=null) EnumItem.traverseBottomUp(visitor);
        if(EnumItemList!=null) EnumItemList.traverseBottomUp(visitor);
        accept(visitor);
    }

    public String toString(String tab) {
        StringBuffer buffer=new StringBuffer();
        buffer.append(tab);
        buffer.append("EnumDeclaration(\n");

        buffer.append(" "+tab+I1);
        buffer.append("\n");

        if(EnumItem!=null)
            buffer.append(EnumItem.toString("  "+tab));
        else
            buffer.append(tab+"  null");
        buffer.append("\n");

        if(EnumItemList!=null)
            buffer.append(EnumItemList.toString("  "+tab));
        else
            buffer.append(tab+"  null");
        buffer.append("\n");

        buffer.append(tab);
        buffer.append(") [EnumDeclaration]");
        return buffer.toString();
    }
}
