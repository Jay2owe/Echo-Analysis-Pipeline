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

def pixels = new ij.process.ShortProcessor(100, 100)
pixels.setValue(500)
pixels.fill()
def image = new ij.ImagePlus("Uniform signal", pixels)
def region = new ij.gui.Roi(10, 10, 50, 50)

def run = analyze(image, region)
def result = run.result
def table = run.table
println table.size()
if (table.size()) println table.getRowAsString(0)
// Uncomment to display or export. Choose an unused filename.
// table.show("Measurements")
// table.saveAs(new File(System.getProperty("user.home"), "measurements.csv").path)
def output = System.getProperty("practice.csv")
if (output) table.saveAs(output)
return table
