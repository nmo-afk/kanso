package dev.kanso.tv;

import static org.junit.Assert.*;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.SystemClock;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowSystemClock;
import java.time.Duration;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AmbientTest {
    @Test public void nativeGradientMovesAndRendersWeatherWithoutNetworkOrStaticImage() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        SystemClock.setCurrentTimeMillis(1798746000000L);
        long now = System.currentTimeMillis();
        JSONObject forecast = new JSONObject().put("schema",1).put("temperature_c",6.1)
                .put("weather_code",3).put("is_day",0).put("observed_at",now/1000);
        context.getSharedPreferences("ambient",Context.MODE_PRIVATE).edit()
                .putString("weather_v2",forecast.toString()).apply();
        AmbientView view = new AmbientView(context);
        assertEquals("6°C · Cloudy", Weather.get(context).current(now).text);
        view.layout(0,0,1920,1080);
        Bitmap first = Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(first));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20));
        Bitmap second = Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(second));
        int changes=0;
        for(int y=0;y<1080;y+=40) for(int x=0;x<1920;x+=40) {
            if(first.getPixel(x,y)!=second.getPixel(x,y)) changes++;
        }
        assertTrue("Gradient should visibly evolve",changes>500);
        assertTrue("Original dark palette remains",Color.luminance(first.getPixel(5,5))<.10f);
        String path=System.getenv("KANSO_AMBIENT_RENDER");
        if(path!=null) try(var output=new java.io.FileOutputStream(path)){
            first.compress(Bitmap.CompressFormat.PNG,100,output);
        }
    }
}
