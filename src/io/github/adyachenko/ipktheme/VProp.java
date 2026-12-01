package io.github.adyachenko.ipktheme;

import android.os.IBinder;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Command-line entry point run as root under app_process (see {@link Cluster#write}):
 *   VProp set &lt;prop&gt; &lt;byte&gt;
 * Talks to car_service over Binder directly. android.car is on the head unit's boot classpath but not in
 * the SDK, hence reflection.
 */
public final class VProp {
    static final String OK = "set ok";

    private VProp() {
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        if (args.length != 3 || !"set".equals(args[0])) {
            System.err.println("usage: VProp set <prop> <byte>");
            System.exit(2);
        }
        int prop = Long.decode(args[1]).intValue();
        byte value = (byte) Integer.decode(args[2]).intValue();

        Method getService = Class.forName("android.os.ServiceManager").getMethod("getService", String.class);
        IBinder carBinder = (IBinder) getService.invoke(null, "car_service");
        if (carBinder == null) {
            System.err.println("car_service is not running");
            System.exit(1);
        }
        Class<?> iCar = Class.forName("android.car.ICar");
        Object car = Class.forName("android.car.ICar$Stub").getMethod("asInterface", IBinder.class)
                .invoke(null, carBinder);
        IBinder propertyBinder = (IBinder) iCar.getMethod("getCarService", String.class).invoke(car, "property");

        Class<?> iProperty = Class.forName("android.car.hardware.property.ICarProperty");
        Object property = Class.forName("android.car.hardware.property.ICarProperty$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, propertyBinder);
        Class<?> valueClass = Class.forName("android.car.hardware.CarPropertyValue");
        Constructor<?> make = valueClass.getConstructor(int.class, int.class, Object.class);
        Object carValue = make.newInstance(prop, 0, new byte[] {value});
        try {
            iProperty.getMethod("setProperty", valueClass).invoke(property, carValue);
        } catch (InvocationTargetException e) {
            System.err.println("setProperty failed: " + e.getCause());
            System.exit(1);
        }
        System.out.println(OK);
    }
}
