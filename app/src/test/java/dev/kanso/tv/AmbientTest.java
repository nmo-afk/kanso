package dev.kanso.tv;

import static org.junit.Assert.*;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.SystemClock;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.util.ReflectionHelpers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AmbientTest {
    // Robolectric can reuse the process after Home tests that disable the weather feed.
    @Before @After public void resetWeather() {
        ReflectionHelpers.setStaticField(Weather.class, "instance", null);
    }

    private AmbientView configuredView(int width, int height) throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        SystemClock.setCurrentTimeMillis(1798746000000L);
        long now = System.currentTimeMillis();
        JSONObject forecast = new JSONObject().put("schema",1).put("temperature_c",6.1)
                .put("weather_code",3).put("is_day",0).put("observed_at",now/1000);
        context.getSharedPreferences("ambient",Context.MODE_PRIVATE).edit().clear()
                .putString("weather_v2",forecast.toString()).apply();
        AmbientView view = new AmbientView(context);
        assertEquals("6°C · Cloudy", Weather.get(context).current(now).text);
        view.layout(0,0,width,height);
        return view;
    }

    @Test public void nativeGradientMovesAndRendersWeatherWithoutNetworkOrStaticImage() throws Exception {
        AmbientView view = configuredView(1920,1080);
        Bitmap first = Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(first));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20));
        Bitmap second = Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(second));
        int changes=0, dark=0;
        for(int y=0;y<1080;y+=40) for(int x=0;x<1920;x+=40) {
            if(first.getPixel(x,y)!=second.getPixel(x,y)) changes++;
            if(Color.luminance(first.getPixel(x,y)) < .12f) dark++;
        }
        assertTrue("Gradient should visibly evolve",changes>500);
        assertTrue("Most of the frame remains dark",dark>900);
        String path=System.getenv("KANSO_AMBIENT_RENDER");
        if(path!=null) try(var output=new java.io.FileOutputStream(path)){
            first.compress(Bitmap.CompressFormat.PNG,100,output);
        }
    }

    @Test public void wavesAdvanceVisiblyInOneSecondWithoutNeedingAClockChange() {
        WaveField waves = new WaveField();
        waves.resize(720, 0xff101b2b);
        Bitmap first = Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);
        Bitmap second = Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);
        waves.draw(new Canvas(first),1280,720,0);
        waves.draw(new Canvas(second),1280,720,1);
        int shifted = 0;
        for (int y = 0; y < 720; y += 16) for (int x = 0; x < 1280; x += 16) {
            int a = first.getPixel(x,y), b = second.getPixel(x,y);
            if (Math.abs(Color.blue(a) - Color.blue(b)) >= 8) shifted++;
        }
        assertTrue("Visible waves within the first second", shifted > 360);
    }

    // Locate the four independently readable rows in the actual composited pixels.
    private List<Rect> rows(Bitmap frame) {
        int w = frame.getWidth(), h = frame.getHeight();
        int[] pixels = new int[w*h];
        frame.getPixels(pixels,0,w,0,0,w,h);
        List<Rect> result = new ArrayList<>();
        Rect row = null;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (Color.red(pixels[y*w+x]) < 144) continue;
                if (row == null || y > row.bottom + 5) {
                    row = new Rect(x,y,x+1,y+1);
                    result.add(row);
                }
                row.union(x,y,x+1,y+1);
            }
        }
        return result;
    }

    @Test public void clockDateWeatherAndCreditMoveAsOneEvenAtFractionalPositions() throws Exception {
        AmbientView view = configuredView(1280,720);
        Bitmap frame = Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        long now = System.currentTimeMillis();
        view.drawFrame(canvas, 0, now);
        List<Rect> initial = rows(frame);
        assertEquals(4, initial.size());
        for (double seconds : new double[]{.0625, 1.37, 5.51, 28.2, 53.7}) {
            view.drawFrame(canvas, seconds, now);
            List<Rect> after = rows(frame);
            assertEquals(4, after.size());
            float dx = after.get(0).exactCenterX() - initial.get(0).exactCenterX();
            float dy = after.get(0).exactCenterY() - initial.get(0).exactCenterY();
            if (seconds > 1) assertTrue("Foreground is drifting", Math.abs(dx) > 10);
            for (int i = 1; i < after.size(); i++) {
                Rect a = initial.get(i), b = after.get(i);
                assertEquals("Row " + i + " left edge", dx, b.left - a.left, 1.5);
                assertEquals("Row " + i + " right edge", dx, b.right - a.right, 1.5);
                assertEquals("Row " + i + " vertical drift", dy, b.exactCenterY() - a.exactCenterY(), 1);
            }
        }
    }
}
