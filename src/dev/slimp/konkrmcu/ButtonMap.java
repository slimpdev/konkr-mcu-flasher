package dev.slimp.konkrmcu;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.Gravity;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;

/** Author-supplied reference plates. Viewing one never advances a session. */
final class ButtonMap extends ImageView {
    ButtonMap(Context context,boolean boot) {
        super(context);
        String description=boot?"Navigation above the left stick and Power on the top edge."
            :"Hold RB, LB, D-pad Left and B together only if calibration is needed.";
        setContentDescription(description+" Tap to enlarge.");
        setAdjustViewBounds(true);
        setScaleType(ScaleType.FIT_CENTER);
        try(InputStream in=context.getAssets().open(boot?"firmware-mode.png":"calibration.png")) {
            Bitmap guide=BitmapFactory.decodeStream(in);
            if(guide==null) return;
            setImageBitmap(guide);
            setOnClickListener(v->{
                Dialog d=new Dialog(context,android.R.style.Theme_Material_NoActionBar_Fullscreen);
                LinearLayout panel=new LinearLayout(context);
                panel.setBackgroundColor(0xff0e1217);
                panel.setOrientation(LinearLayout.VERTICAL);
                TextView caption=new TextView(context);
                caption.setText(boot?"Reference only. Do not enter firmware mode.  •  Tap to close":"Calibration reset  •  Tap to close");
                caption.setGravity(Gravity.CENTER);
                caption.setTextColor(boot?0xffffcf76:0xff76e1bc);
                caption.setTextSize(15);
                caption.setPadding(8,8,8,8);
                panel.addView(caption);
                ImageView full=new ImageView(context);
                full.setImageBitmap(guide);
                full.setContentDescription(description);
                full.setScaleType(ScaleType.FIT_CENTER);
                panel.addView(full,new LinearLayout.LayoutParams(-1,0,1));
                panel.setOnClickListener(t->d.dismiss());
                d.setContentView(panel);
                d.show();
                Window window=d.getWindow();
                window.setLayout(-1,-1);
            });
        } catch(IOException unavailable) { setVisibility(GONE); }
    }
}
