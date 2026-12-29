using Android.App;
using Android.OS;
using Android.Views;
using Android.Widget;
using James.Android;
using System.Text;

namespace JamesSample;

[Activity(Name = "@ID@.MainActivity", Label = "@APP@", MainLauncher = true, Exported = true,
    Theme = "@android:style/Theme.Material.NoActionBar")]
public class MainActivity : Activity
{
    private readonly GuardedLong balance = new(42,0,9999);
    protected override async void OnCreate(Bundle? savedInstanceState)
    {
        base.OnCreate(savedInstanceState);
        var label = new TextView(this) { TextSize = 21, Gravity = GravityFlags.Center, Text = "Verifying signed files…" };
        label.SetTextColor(global::Android.Graphics.Color.Rgb(127,232,187));
        label.SetBackgroundColor(global::Android.Graphics.Color.Rgb(16,21,28));
        SetContentView(label);
        try
        {
            for (int attempt=0; attempt<600 && !JamesRuntime.IsVerified && !JamesRuntime.HasFailed; attempt++)
                await Task.Delay(100);
            JamesRuntime.RequireVerified();
            string text=Encoding.UTF8.GetString(JamesRuntime.ReadAsset(this,"status.txt")).Trim();
            void Refresh() => label.Text = "@APP@\n\nRelease verified\n" + text + "\n\nGuarded balance   " + balance.Value + "\nTap to add 1";
            Refresh();
            label.Click += (_,_) => {
                if (JamesRuntime.IsVerified && balance.Value<9999) balance.Add(1);
                Refresh();
            };
        }
        catch (Exception ex)
        {
            global::Android.Util.Log.Error("JamesDemo", ex.ToString());
            label.Text = "Verification failed";
        }
    }
}
