package rs.ac.bg.etf.pp1;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.apache.log4j.Logger;

import rs.ac.bg.etf.pp1.ast.*;
import rs.etf.pp1.symboltable.Tab;
import rs.etf.pp1.symboltable.concepts.Obj;
import rs.etf.pp1.symboltable.concepts.Struct;

public class SemanticAnalyzer extends VisitorAdaptor {

    Logger log = Logger.getLogger(getClass());
    private boolean errorFound = false;

    public void reportError(String msg, SyntaxNode info) {
        errorFound = true;
        StringBuilder sb = new StringBuilder(msg);
        int line = (info == null) ? 0 : info.getLine();
        if (line != 0) sb.append(" na liniji ").append(line);
        log.error(sb.toString());
    }

    public void reportInfo(String msg, SyntaxNode info) {
        StringBuilder sb = new StringBuilder(msg);
        int line = (info == null) ? 0 : info.getLine();
        if (line != 0) sb.append(" na liniji ").append(line);
        log.info(sb.toString());
    }

    /**
     * Reports symbol usage in the required format:
     *   [kind] line: N | symbol: name | object: Obj
     */
    private void reportSymbolUsage(String kind, Obj obj, SyntaxNode info) {
        int line = (info == null) ? 0 : info.getLine();
        log.info("[" + kind + "] line: " + line
                + " | symbol: " + obj.getName()
                + " | object: " + obj);
    }

    public boolean valid() {
        return !errorFound;
    }

    // =================== State ===================

    private Obj objectProgram;
    private Struct structType;                      // most recently resolved type

    private Struct currentReturnType = Tab.noType;  // return type of current method
    private boolean inMethod = false;
    private boolean returnFound = false;
    private int formalParamCount = 0;
    private boolean mainFound = false;
    
    private int totalVars = 0;

    // Track formal parameter names for the current method (to distinguish from local vars)
    private final Set<String> formalParamNames = new HashSet<>();
    // Track global variable/constant names (program scope, declared before any method)
    private final Set<String> globalSymbolNames = new HashSet<>();

    // Constant value tracking (set by ConstValue* visitors before ConstItemDecl)
    private int currentConstValue = 0;
    private Struct currentConstType = null;

    // Enum item collection (filled by EnumItemDecl, consumed by EnumDeclaration)
    private int enumCounter = 0;
    private final List<String> enumItemNames = new ArrayList<>();
    private final List<Integer> enumItemValues = new ArrayList<>();

    // =================== Helpers ===================

    public int getTotalVars() {
        return totalVars;
    }
    
    private Struct boolType() {
        Obj boolObj = Tab.find("bool");
        return (boolObj != Tab.noObj) ? boolObj.getType() : Tab.intType;
    }

    /** Enum types are represented as Struct.Class; treat them as int-compatible. */
    private boolean isEnumType(Struct s) {
        return s != null && s.getKind() == Struct.Class;
    }

    private boolean isNumeric(Struct s) {
        return s == Tab.intType || s.getKind() == Struct.Int || isEnumType(s);
    }

    private boolean isPrintable(Struct s) {
        return s == Tab.intType || s == Tab.charType
                || s.getKind() == Struct.Int || s.getKind() == Struct.Char
                || s.equals(boolType()) || isEnumType(s);
    }

    private boolean isReadable(Struct s) {
        return s == Tab.intType || s == Tab.charType
                || s.getKind() == Struct.Int || s.getKind() == Struct.Char
                || s.equals(boolType()) || isEnumType(s);
    }

    /** True if a value of type src can be assigned to a target of type dst. */
    private boolean assignableTo(Struct src, Struct dst) {
        if (dst == null || src == null) return false;
        if (src == Tab.noType || dst == Tab.noType) return false;
        // Enum (Struct.Class) and int are mutually assignable
        if (isNumeric(src) && isNumeric(dst)) return true;
        return src.equals(dst);
    }

    /** Collect designator suffixes in left-to-right order. */
    private List<DesignatorSuffix> collectSuffixes(DesignatorSuffixList list) {
        List<DesignatorSuffix> result = new ArrayList<>();
        while (list instanceof DesignatorSuffixListMany) {
            DesignatorSuffixListMany many = (DesignatorSuffixListMany) list;
            result.add(0, many.getDesignatorSuffix());
            list = many.getDesignatorSuffixList();
        }
        return result;
    }

    /**
     * Classify the kind of a used symbol for detection reporting.
     * Differentiates symbolic constants, global/local variables, formal parameters,
     * function calls and array element accesses.
     */
    private String classifySymbol(Obj obj) {
        switch (obj.getKind()) {
            case Obj.Con:  return "Symbolic constant";
            case Obj.Meth: return "Function call";
            case Obj.Elem: return "Array element access";
            case Obj.Var:
                if (formalParamNames.contains(obj.getName())) return "Formal parameter";
                if (globalSymbolNames.contains(obj.getName())) return "Global variable";
                return "Local variable";
            default: return "Symbol";
        }
    }

    // =================== Actual parameter helpers ===================

    /** Count actual parameters in a call. */
    private int countActualParams(ActParsOpt actParsOpt) {
        if (actParsOpt instanceof ActParsAbsent) return 0;
        ActParsListNode node = (ActParsListNode) ((ActParsPresent) actParsOpt).getActPars();
        return 1 + countActParsList(node.getActParsList());
    }

    private int countActParsList(ActParsList list) {
        if (list instanceof ActParsListEmpty) return 0;
        return 1 + countActParsList(((ActParsListMany) list).getActParsList());
    }

    /**
     * Check that the number of actual parameters matches the method's formal params.
     * (Level B requirement — parameter count validation at call sites.)
     */
    private void checkActualParams(Obj methodObj, ActParsOpt actParsOpt, SyntaxNode info) {
        int nFormal = methodObj.getLevel();  // set via setLevel(formalParamCount) at declaration
        int nActual = countActualParams(actParsOpt);
        if (nActual != nFormal) {
            reportError("Pogresan broj argumenata pri pozivu '" + methodObj.getName()
                    + "': ocekivano " + nFormal + ", dato " + nActual, info);
        }
    }

    // =================== Program ===================

    @Override
    public void visit(ProgramIdent programIdent) {
        objectProgram = Tab.insert(Obj.Prog, programIdent.getI1(), Tab.noType);
        Tab.openScope();
    }

    @Override
    public void visit(ProgramDecl programDecl) {
        if (!mainFound)
            reportError("Program nema main() metodu", programDecl);
        Tab.chainLocalSymbols(objectProgram);
        Tab.closeScope();
    }

    // =================== Type ===================

    @Override
    public void visit(TypeIdent type) {
        Obj typeObject = Tab.find(type.getI1());
        if (typeObject == Tab.noObj) {
            reportError("Ne postoji tip podataka " + type.getI1(), type);
            type.struct = structType = Tab.noType;
        } else if (typeObject.getKind() != Obj.Type) {
            reportError("Neodgovarajuci tip podataka " + type.getI1(), type);
            type.struct = structType = Tab.noType;
        } else {
            type.struct = structType = typeObject.getType();
        }
    }

    // =================== Constants ===================

    @Override
    public void visit(ConstValueNum constValueNum) {
        currentConstValue = constValueNum.getN1();
        currentConstType = Tab.intType;
    }

    @Override
    public void visit(ConstValueChar constValueChar) {
        currentConstValue = constValueChar.getC1();
        currentConstType = Tab.charType;
    }

    @Override
    public void visit(ConstValueBool constValueBool) {
        currentConstValue = constValueBool.getB1();
        currentConstType = boolType();
    }

    @Override
    public void visit(ConstItemDecl constItemDecl) {
        String name = constItemDecl.getI1();
        if (Tab.currentScope().findSymbol(name) != null) {
            reportError("Simbol '" + name + "' je vec deklarisan", constItemDecl);
            return;
        }
        if (currentConstType == null || !currentConstType.equals(structType)) {
            reportError("Nekompatibilan tip vrednosti za konstantu " + name, constItemDecl);
            return;
        }
        Obj constObj = Tab.insert(Obj.Con, name, structType);
        constObj.setAdr(currentConstValue);
        if (!inMethod) globalSymbolNames.add(name);
        reportInfo("Deklarisana konstanta " + name + " = " + currentConstValue, constItemDecl);
    }

    // =================== Variables ===================

    @Override
    public void visit(VarItemDecl varItemDecl) {
        String name = varItemDecl.getI1();
        
        if (Tab.currentScope().findSymbol(name) != null) {
            reportError("Simbol '" + name + "' je vec deklarisan", varItemDecl);
            return;
        }
        
        Struct varType = structType;
        if (varItemDecl.getArrayOpt() instanceof ArrayYes) {
            varType = new Struct(Struct.Array, structType);
        }
        
        Tab.insert(Obj.Var, name, varType);
        
        if (!inMethod) {
        	globalSymbolNames.add(name);
        	totalVars++;
        }
        reportInfo("Deklarisana promenljiva " + name, varItemDecl);
    }

    // =================== Enums ===================

    @Override
    public void visit(EnumItemDecl enumItemDecl) {
        int value;
        if (enumItemDecl.getEnumValueOpt() instanceof EnumValueAssigned) {
            value = ((EnumValueAssigned) enumItemDecl.getEnumValueOpt()).getN1();
            enumCounter = value + 1;
        } else {
            value = enumCounter++;
        }
        enumItemNames.add(enumItemDecl.getI1());
        enumItemValues.add(value);
    }

    @Override
    public void visit(EnumDeclaration enumDeclaration) {
        String name = enumDeclaration.getI1();
        if (Tab.find(name) != Tab.noObj) {
            reportError("Simbol '" + name + "' vec postoji", enumDeclaration);
            enumItemNames.clear();
            enumItemValues.clear();
            enumCounter = 0;
            return;
        }

        Struct enumStruct = new Struct(Struct.Class);
        Obj enumTypeObj = Tab.insert(Obj.Type, name, enumStruct);

        Tab.openScope();
        for (int i = 0; i < enumItemNames.size(); i++) {
            String itemName = enumItemNames.get(i);
            if (Tab.currentScope().findSymbol(itemName) != null) {
                reportError("Duplikat enum stavke '" + itemName + "'", enumDeclaration);
                continue;
            }
            Obj item = Tab.insert(Obj.Con, itemName, Tab.intType);
            item.setAdr(enumItemValues.get(i));
        }
        Tab.chainLocalSymbols(enumTypeObj);
        Tab.closeScope();

        reportInfo("Deklarisan enum " + name, enumDeclaration);
        enumItemNames.clear();
        enumItemValues.clear();
        enumCounter = 0;
    }

    // =================== Methods ===================

    /**
     * MethodType is always the first child visited in a MethodDeclaration
     * (bottom-up traversal). We open the method scope here so that formal
     * params and local variables are inserted into it during subsequent visits.
     */
    @Override
    public void visit(MethodTypeType methodTypeType) {
        currentReturnType = structType;  // structType already set by TypeIdent inside MethodTypeType
        inMethod = true;
        Tab.openScope();
        returnFound = false;
        formalParamCount = 0;
        formalParamNames.clear();
    }

    @Override
    public void visit(MethodTypeVoid methodTypeVoid) {
        currentReturnType = Tab.noType;
        inMethod = true;
        Tab.openScope();
        returnFound = false;
        formalParamCount = 0;
        formalParamNames.clear();
    }

    @Override
    public void visit(FormParDecl formParDecl) {
        String name = formParDecl.getI2();
        if (Tab.currentScope().findSymbol(name) != null) {
            reportError("Formalni parametar '" + name + "' je vec deklarisan", formParDecl);
            return;
        }
        Struct parType = formParDecl.getType().struct;
        if (formParDecl.getArrayOpt() instanceof ArrayYes) {
            parType = new Struct(Struct.Array, parType);
        }
        Tab.insert(Obj.Var, name, parType);
        formalParamNames.add(name);
        formalParamCount++;
    }

    @Override
    public void visit(MethodDeclaration methodDeclaration) {
        String name = methodDeclaration.getMethodIdent().getI1();

        // Check for missing return statement in non-void methods
        if (currentReturnType != Tab.noType && !returnFound)
            reportError("Metoda '" + name + "' nema return naredbu", methodDeclaration);

        // Insert method Obj into the enclosing (global) scope
        if (Tab.currentScope().getOuter().findSymbol(name) != null) {
            reportError("Metoda '" + name + "' je vec deklarisana", methodDeclaration);
            
        } else {
            Obj methodObj = new Obj(Obj.Meth, name, currentReturnType);
            methodObj.setLevel(formalParamCount);  // level stores nFpars for methods
            Tab.currentScope().getOuter().addToLocals(methodObj);
            Tab.chainLocalSymbols(methodObj);

            if ("main".equals(name)) {
                if (currentReturnType != Tab.noType || formalParamCount != 0)
                    reportError("Metoda 'main' mora biti void i bez parametara", methodDeclaration);
                else
                    mainFound = true;
            }
            reportInfo("Deklarisana metoda " + name, methodDeclaration);
        }

        Tab.closeScope();
        inMethod = false;
        returnFound = false;
        formalParamCount = 0;
        formalParamNames.clear();
        currentReturnType = Tab.noType;
    }

    // =================== Designators ===================

    @Override
    public void visit(DesignatorIdent designatorIdent) {
        String name = designatorIdent.getI1();
        Obj found = Tab.find(name);
        if (found == Tab.noObj) {
            reportError("Simbol '" + name + "' nije deklarisan", designatorIdent);
            designatorIdent.obj = Tab.noObj;
            return;
        }

        // Symbol usage detection — methods are reported at the call site to avoid double-reporting
        if (found.getKind() != Obj.Meth) {
            reportSymbolUsage(classifySymbol(found), found, designatorIdent);
        }

        Obj currentObj = found;
        List<DesignatorSuffix> suffixes = collectSuffixes(designatorIdent.getDesignatorSuffixList());

        for (DesignatorSuffix suffix : suffixes) {
            if (currentObj == Tab.noObj) break;

            if (suffix instanceof DesignatorField) {
                String fieldName = ((DesignatorField) suffix).getI1();
                Obj member = null;
                if (currentObj.getKind() == Obj.Type) {
                    // Enum (and class) types: members are in the Obj's local symbols
                    // (placed there by Tab.chainLocalSymbols in EnumDeclaration)
                    for (Obj local : currentObj.getLocalSymbols()) {
                        if (local.getName().equals(fieldName)) {
                            member = local;
                            break;
                        }
                    }
                } else {
                    Struct objType = currentObj.getType();
                    if (objType.getKind() != Struct.Class) {
                        reportError("Pristup polju '" + fieldName + "' nije moguc - nije klasni tip", suffix);
                        currentObj = Tab.noObj;
                        break;
                    }
                    member = objType.getMembersTable().searchKey(fieldName);
                }
                if (member == null) {
                    reportError("Polje '" + fieldName + "' ne postoji u '" + currentObj.getName() + "'", suffix);
                    currentObj = Tab.noObj;
                    break;
                }
                currentObj = member;

            } else if (suffix instanceof DesignatorLength) {
                if (currentObj.getType().getKind() != Struct.Array) {
                    reportError("Operator .length se moze primeniti samo na nizove", suffix);
                    currentObj = Tab.noObj;
                    break;
                }
                currentObj = new Obj(Obj.Con, "length", Tab.intType);

            } else if (suffix instanceof DesignatorArrayElem) {
                if (currentObj.getType().getKind() != Struct.Array) {
                    reportError("Promenljiva nije niz", suffix);
                    currentObj = Tab.noObj;
                    break;
                }
                DesignatorArrayElem elemSuffix = (DesignatorArrayElem) suffix;
                if (elemSuffix.getExpr().struct != null && !isNumeric(elemSuffix.getExpr().struct))
                    reportError("Indeks niza mora biti int", suffix);
                Obj elemObj = new Obj(Obj.Elem, "", currentObj.getType().getElemType());
                // Level B: array element access detection
                reportSymbolUsage("Array element access", elemObj, suffix);
                currentObj = elemObj;
            }
        }

        designatorIdent.obj = currentObj;
    }

    // =================== Factors ===================

    @Override
    public void visit(FactorNum factorNum) {
        factorNum.struct = Tab.intType;
    }

    @Override
    public void visit(FactorChar factorChar) {
        factorChar.struct = Tab.charType;
    }

    @Override
    public void visit(FactorBool factorBool) {
        factorBool.struct = boolType();
    }

    @Override
    public void visit(FactorDesignator factorDesignator) {
        Obj obj = factorDesignator.getDesignator().obj;
        if (obj == null || obj == Tab.noObj) {
            factorDesignator.struct = Tab.noType;
            return;
        }
        if (factorDesignator.getFactorCallOpt() instanceof FactorCallPresent) {
            // Function call in expression — validate (Level B)
            if (obj.getKind() != Obj.Meth) {
                reportError("'" + obj.getName() + "' nije metoda", factorDesignator);
                factorDesignator.struct = Tab.noType;
                return;
            }
            if (obj.getType() == Tab.noType) {
                reportError("void metoda ne moze se koristiti u izrazu", factorDesignator);
                factorDesignator.struct = Tab.noType;
                return;
            }
            FactorCallPresent callPresent = (FactorCallPresent) factorDesignator.getFactorCallOpt();
            checkActualParams(obj, callPresent.getActParsOpt(), factorDesignator);
            reportSymbolUsage("Function call", obj, factorDesignator);
            factorDesignator.struct = obj.getType();
        } else {
            factorDesignator.struct = obj.getType();
        }
    }

    @Override
    public void visit(FactorNew factorNew) {
        Struct baseType = factorNew.getType().struct;
        if (factorNew.getNewArrayOpt() instanceof NewArrayPresent) {
            NewArrayPresent arrayPresent = (NewArrayPresent) factorNew.getNewArrayOpt();
            Struct indexType = arrayPresent.getExpr().struct;
            if (indexType != null && !isNumeric(indexType))
                reportError("Velicina niza mora biti int", factorNew);
            factorNew.struct = new Struct(Struct.Array, baseType);
        } else {
            factorNew.struct = baseType;
        }
    }

    @Override
    public void visit(FactorExpr factorExpr) {
        factorExpr.struct = factorExpr.getExpr().struct;
    }

    // =================== Terms and AddExpr ===================

    @Override
    public void visit(TermFactor termFactor) {
        termFactor.struct = termFactor.getFactor().struct;
    }

    @Override
    public void visit(TermMulDivMod termMulDivMod) {
        Struct left = termMulDivMod.getTerm().struct;
        Struct right = termMulDivMod.getFactor().struct;
        if (left == null || right == null || !isNumeric(left) || !isNumeric(right))
            reportError("Operandi mnozenja/deljenja moraju biti int", termMulDivMod);
        termMulDivMod.struct = Tab.intType;
    }

    @Override
    public void visit(AddExprTerm addExprTerm) {
        addExprTerm.struct = addExprTerm.getTerm().struct;
    }

    @Override
    public void visit(AddExprPlusMinus addExprPlusMinus) {
        Struct left = addExprPlusMinus.getAddExpr().struct;
        Struct right = addExprPlusMinus.getTerm().struct;
        if (left == null || right == null || !isNumeric(left) || !isNumeric(right))
            reportError("Operandi sabiranja/oduzimanja moraju biti int", addExprPlusMinus);
        addExprPlusMinus.struct = Tab.intType;
    }

    @Override
    public void visit(AddExprUnaryMinus addExprUnaryMinus) {
        Struct operand = addExprUnaryMinus.getTerm().struct;
        if (operand == null || !isNumeric(operand))
            reportError("Operand unarnog minusa mora biti int", addExprUnaryMinus);
        addExprUnaryMinus.struct = Tab.intType;
    }

    @Override
    public void visit(RelExprNode relExprNode) {
        relExprNode.struct = relExprNode.getAddExpr().struct;
    }

    // =================== Conditions ===================

    @Override
    public void visit(CondFactNode condFactNode) {
        Struct leftType = condFactNode.getRelExpr().struct;
        if (leftType == null) leftType = Tab.noType;

        if (condFactNode.getCondFactRelopOpt() instanceof CondFactNoRelop) {
            // No relational operator: propagate the expression type unchanged.
            // Condition-type validation belongs at the if/for/switch visitors, not here,
            // because ALL expressions pass through this node (grammar design).
            condFactNode.struct = leftType;
        } else {
            // Relational expression — both sides must have compatible types
            CondFactWithRelop withRelop = (CondFactWithRelop) condFactNode.getCondFactRelopOpt();
            Struct rightType = withRelop.getRelExpr().struct;
            if (rightType == null) rightType = Tab.noType;
            boolean compatible = leftType.equals(rightType)
                    || (isNumeric(leftType) && isNumeric(rightType));
            if (!compatible)
                reportError("Nekompatibilni tipovi u relacionom izrazu", condFactNode);
            condFactNode.struct = boolType();
        }
    }

    @Override
    public void visit(CondTermNode condTermNode) {
        condTermNode.struct = condTermNode.getCondFact().struct;
    }

    @Override
    public void visit(ConditionNode conditionNode) {
        conditionNode.struct = conditionNode.getCondTerm().struct;
    }

    @Override
    public void visit(ExprCond exprCond) {
        exprCond.struct = exprCond.getCondition().struct;
    }

    @Override
    public void visit(ExprTernary exprTernary) {
        Struct condType = exprTernary.getCondition().struct;
        if (condType == null || !condType.equals(boolType()))
            reportError("Uslov ternarnog operatora mora biti bool", exprTernary);
        Struct thenType = exprTernary.getExpr().struct;
        Struct elseType = exprTernary.getExpr1().struct;
        if (thenType == null || elseType == null || !thenType.equals(elseType))
            reportError("Grane ternarnog operatora moraju imati isti tip", exprTernary);
        exprTernary.struct = (thenType != null) ? thenType : Tab.noType;
    }

    // =================== Statements ===================

    @Override
    public void visit(DesignatorAssign designatorAssign) {
        Obj lhs = designatorAssign.getDesignator().obj;
        Struct rhs = designatorAssign.getExpr().struct;

        if (lhs == null || lhs == Tab.noObj) return;
        if (lhs.getKind() == Obj.Con) {
            reportError("Konstantama se ne moze dodeliti vrednost", designatorAssign);
            return;
        }
        if (lhs.getKind() != Obj.Var && lhs.getKind() != Obj.Elem) {
            reportError("Leva strana dodele mora biti promenljiva", designatorAssign);
            return;
        }
        if (rhs == null || rhs == Tab.noType) return;
        if (!assignableTo(rhs, lhs.getType()))
            reportError("Nekompatibilni tipovi pri dodeli vrednosti", designatorAssign);
    }

    @Override
    public void visit(DesignatorCall designatorCall) {
        Obj obj = designatorCall.getDesignator().obj;
        if (obj == null || obj == Tab.noObj) return;
        if (obj.getKind() != Obj.Meth) {
            reportError("'" + obj.getName() + "' nije metoda", designatorCall);
            return;
        }
        // Level B: check parameter count and report function call usage
        checkActualParams(obj, designatorCall.getActParsOpt(), designatorCall);
        reportSymbolUsage("Function call", obj, designatorCall);
    }

    @Override
    public void visit(DesignatorInc designatorInc) {
        Obj obj = designatorInc.getDesignator().obj;
        if (obj == null || obj == Tab.noObj) return;
        if (obj.getKind() == Obj.Con)
            reportError("Inkrement se ne moze primeniti na konstantu", designatorInc);
        else if (obj.getKind() != Obj.Var && obj.getKind() != Obj.Elem)
            reportError("Inkrement zahteva promenljivu", designatorInc);
        else if (!isNumeric(obj.getType()))
            reportError("Inkrement se moze primeniti samo na int", designatorInc);
    }

    @Override
    public void visit(DesignatorDec designatorDec) {
        Obj obj = designatorDec.getDesignator().obj;
        if (obj == null || obj == Tab.noObj) return;
        if (obj.getKind() == Obj.Con)
            reportError("Dekrement se ne moze primeniti na konstantu", designatorDec);
        else if (obj.getKind() != Obj.Var && obj.getKind() != Obj.Elem)
            reportError("Dekrement zahteva promenljivu", designatorDec);
        else if (!isNumeric(obj.getType()))
            reportError("Dekrement se moze primeniti samo na int", designatorDec);
    }

    @Override
    public void visit(MatchedReturn matchedReturn) {
        if (!inMethod) {
            reportError("Return naredba van metode", matchedReturn);
            return;
        }
        if (matchedReturn.getReturnExprOpt() instanceof ReturnExprPresent) {
            Struct returnedType = ((ReturnExprPresent) matchedReturn.getReturnExprOpt()).getExpr().struct;
            if (currentReturnType == Tab.noType)
                reportError("void metoda ne sme vracati vrednost", matchedReturn);
            else if (returnedType == null || !assignableTo(returnedType, currentReturnType))
                reportError("Nekompatibilan tip povratne vrednosti", matchedReturn);
        } else {
            if (currentReturnType != Tab.noType)
                reportError("Non-void metoda mora vracati vrednost", matchedReturn);
        }
        returnFound = true;
    }

    @Override
    public void visit(MatchedRead matchedRead) {
        Obj obj = matchedRead.getDesignator().obj;
        if (obj == null || obj == Tab.noObj) return;
        if (!isReadable(obj.getType()))
            reportError("read() se moze primeniti samo na int, char ili bool", matchedRead);
        if (obj.getKind() == Obj.Con)
            reportError("read() se ne moze primeniti na konstantu", matchedRead);
        if (obj.getKind() != Obj.Var && obj.getKind() != Obj.Elem)
            reportError("read() zahteva promenljivu", matchedRead);
    }

    @Override
    public void visit(MatchedPrint matchedPrint) {
        Struct exprType = matchedPrint.getExpr().struct;
        if (exprType == null || !isPrintable(exprType))
            reportError("print() argument mora biti int, char ili bool", matchedPrint);
    }

    // NOTE: With bottom-up traversal MatchedFor fires AFTER the loop body,
    // so break/continue context-checking cannot be implemented reliably.
}
