# Echo Analysis Pipeline | Measure signal in one region

[Use the Fiji interface](FIJI.md) | [Arguments](#arguments) | [Result object](#result-object) | [Worked example](#worked-example) | [Export CSV](#export-csv)

## Quick example

[Install the plugin](FIJI.md#install). [Download Practice.groovy](https://raw.githubusercontent.com/Jay2owe/Echo-Analysis-Pipeline/main/demo/Practice.groovy) with **Save link as**. Open the file in the Fiji Script Editor, select **Language > Groovy** and click **Run**. The script creates its own input and prints the row count and first row. It requires no plots.

The script defines `analyze(image, region)`. To change settings, edit its opening lines. This is the complete wrapper around the plugin call.

```groovy
def analyze(image, region) {
    def result = echo.pipeline.image.ThreadSafeMeasure.measure(image, region)
    def table = new ij.measure.ResultsTable()
    table.incrementCounter()
    table.addValue("Area", result.area)
    table.addValue("Mean", result.mean)
    table.addValue("IntDen", result.intDen)
    table.addValue("RawIntDen", result.rawIntDen)
    return [result: result, table: table]
}
```

## Arguments

These are the settings used in this example. Optional alternatives are marked separately.

| Input or setting | Meaning |
| --- | --- |
| `image` | Intensity image. Select the intended plane first. |
| `region` | ImageJ region of interest in image coordinates. |
| `measure(image, region)` | Measure the region without launching the acquisition workflow. |

## Result object

`run.table` is an ImageJ ResultsTable ready for export. It has **1 rows** in this run. `run.result` holds the plugin output, including details outside the table. The following names apply to `r = run.result` unless stated otherwise. Optional outputs may be empty or unavailable.

| Member | Meaning |
| --- | --- |
| `area` | Region area in square pixels on this uncalibrated image. |
| `mean` | Average intensity within the selection. |
| `intDen` | Integrated density, area times mean. |
| `rawIntDen` | Sum of raw pixel intensities. |
| `ctcf` | Background-corrected total fluorescence from measureWithBackground(image, region, background). |
| `percentArea` | Area percentage from measureThresholded(image, region, low, high). |

## Accessing results

Insert these lines immediately after `def run = analyze(image, region)` in [the script](../demo/Practice.groovy). Row indices start at zero. Use the exact column heading, including spaces and units.

```groovy
def r = run.result
println r.mean
println r.rawIntDen
println run.table.getHeadings()
if (run.table.size()) {
    println run.table.getValue("Area", 0)
}
```

## Worked example

A 50 by 50 square contains 2500 pixels at intensity 500. The raw sum is 1250000. Acquisition setup and manual region drawing still require the interface.

Selected columns from the practice CSV. For longer tables the first two rows and last row are shown.

| Area | Mean | IntDen | RawIntDen |
| --- | --- | --- | --- |
| 2500 | 500 | 1250000 | 1250000 |

To inspect all rows, uncomment `table.show("Measurements")` in the script.

## Export CSV

Insert this after the analysis call. The temporary filename prevents overwriting earlier results. The printed path identifies the saved file.

```groovy
def csv = File.createTempFile("measurements-", ".csv", new File(System.getProperty("user.home")))
run.table.saveAs(csv.path)
println csv.path
```

## Use your own data

Save the downloaded script in your home folder. In a **new** Groovy script, load its method without running the practice input. Select the image and draw the region first.

```groovy
def script = new GroovyShell(this.class.classLoader).parse(new File(System.getProperty("user.home"), "Practice.groovy"))
def image = ij.IJ.getImage()
def region = image.getRoi()
def run = script.analyze(image, region)
def r = run.result
println run.table.size()
```

## Troubleshooting

For a background correction, choose a separate background region on the same image. Avoid including foreground signal.
