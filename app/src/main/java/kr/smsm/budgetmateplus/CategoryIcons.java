package kr.smsm.budgetmateplus;

import android.app.AlertDialog;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

/** A category keeps its image and colour regardless of amount, rank or list order. */
enum CategoryIcons {
    FOOD(cat_food,0xffd46c32), SHOPPING(cat_shopping,0xff00886f),
    TRANSIT(cat_transit,0xff4279d9), LIVING(cat_living,0xffb37917),
    COFFEE(cat_coffee,0xff975740), HOUSING(cat_housing,0xff6f60c5),
    HEALTH(cat_health,0xffd44463), CULTURE(cat_culture,0xff9e4db2),
    PET(cat_pet,0xffac743e), EDUCATION(cat_education,0xff227f9e),
    TRIP(cat_trip,0xff398047), OCCASION(cat_occasion,0xffce528a),
    OTHER(cat_other,0xff657188), UNKNOWN(cat_unknown,0xff8b7868),
    REST(ic_more,0xff9ca6b3), SALARY_PAY(cat_salary,GREEN),
    SAVINGS(cat_saving,BLUE), DEPOSIT(ic_in,GREEN),
    TRANSFER(ic_swap,0xff727e90), PENDING(ic_credit,0xff727e90);

    final int icon,color;
    CategoryIcons(int icon,int color){this.icon=icon;this.color=color;}
    static CategoryIcons named(String category){
        if(category==null)return UNKNOWN;
        switch(category){
            case "식비":return FOOD;
            case "쇼핑":return SHOPPING;
            case "교통":return TRANSIT;
            case "생활":return LIVING;
            case "카페":return COFFEE;
            case "주거·통신":return HOUSING;
            case "건강":return HEALTH;
            case "문화·여가":return CULTURE;
            case "반려동물":return PET;
            case "교육":return EDUCATION;
            case "여행":return TRIP;
            case "경조사":return OCCASION;
            case "기타":return OTHER;
            case "그 외":return REST;
            default:return UNKNOWN;
        }
    }
    static CategoryIcons of(Entry e){
        if(e.kind==SAVING)return SAVINGS;
        if(e.kind==INCOME)return e.salary()?SALARY_PAY:DEPOSIT;
        if(e.kind==MOVE)return TRANSFER;
        if(e.kind==HOLD)return PENDING;
        return named(e.category);
    }
    void attach(BaseScreen a,TextView label,int size){
        Drawable image=a.getDrawable(icon).mutate();
        image.setBounds(0,0,a.dp(size),a.dp(size));image.setTint(color);
        label.setCompoundDrawablesRelative(image,null,null,null);
        label.setCompoundDrawablePadding(a.dp(size<18?4:10));
    }
    static void choose(MainActivity a,String title,String selected,Consumer<String> onPick){
        ArrayAdapter<String> items=new ArrayAdapter<String>(a,android.R.layout.simple_list_item_1,CATS){
            @Override public View getView(int index,View reusable,ViewGroup parent){
                String key=getItem(index);
                boolean current=key.equals(selected);
                TextView t=a.one(key,15.5f,INK,current);
                a.pad(t,21,8);t.setGravity(Gravity.CENTER_VERTICAL);
                t.setMinHeight(a.dp(49));t.setSelected(current);
                CategoryIcons item=named(key);item.attach(a,t,23);
                if(current){
                    Drawable tick=a.getDrawable(ic_tick).mutate();tick.setTint(item.color);
                    tick.setBounds(0,0,a.dp(19),a.dp(19));
                    t.setCompoundDrawablesRelative(t.getCompoundDrawablesRelative()[0],null,tick,null);
                    t.setBackgroundColor(tint(item.color,.075f));
                }
                return t;
            }
        };
        new AlertDialog.Builder(a).setTitle(title).setAdapter(items,(d,i)->onPick.accept(items.getItem(i)))
            .setNegativeButton("취소",null).show();
    }
}
