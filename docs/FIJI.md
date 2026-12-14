# Echo Analysis Pipeline

Process an Echo microscope acquisition.

[Run in Fiji](#run-in-fiji) | [Read and save results](#read-and-save-results) | [Worked example](#worked-example) | [Automation](#automation) | [Numerical results and CSV](Analysis.md)

## Install

You need the compiled plugin JAR. The repository provides installation instructions for a source build. See the [installation instructions](../README.md#installation) to obtain the JAR from source. Copy it to the Fiji `plugins` folder and restart Fiji. Check for **Plugins > Echo Analysis Pipeline**.

## Prepare your data

Copy one complete acquisition folder including ScanInfo.xml. Preserve the original tile and channel layout.

## Run in Fiji

1. Open **Plugins > Echo Analysis Pipeline**.
2. Choose the dataset directory and check channel assignments from metadata.
3. Select the analyses, review projection and background settings, then run.

## Settings

Visualisation produces processed images. Select the measurement workflow for numerical outputs. Keep projection settings consistent across comparable acquisitions.

## Read and save results

Inspect Images or Tiles for channel images and merges, ROIs for saved selections and Data Analysis for measurement outputs. Keep .echo/config.json to identify the settings used.

## Worked example

Start with one field and two channels. Compare each channel against the merge and check that the selected region covers the same feature before processing more fields.

### Example output

A 50 by 50 square contains 2500 pixels at intensity 500. The raw sum is 1250000. Acquisition setup and manual region drawing still require the interface.

| Area | Mean | IntDen | RawIntDen |
| --- | --- | --- | --- |
| 2500 | 500 | 1250000 | 1250000 |

[Reproduce this table with the practice script](Analysis.md#worked-example).

## Automation

[Run a self-contained Groovy example and export measurements](Analysis.md).

Open **Plugins > New > Macro** in Fiji. Replace the path with a copy of the acquisition folder. The numbers select stages. Stay at the computer for setup and region drawing. For unattended measurements of existing regions, use the numerical example above. Paste the command and choose **Run**.

```java
run("Echo Analysis Pipeline", "dir=[C:\\path\\to\\data] analyses=0,1,3 verbose quality_report");
```

## Troubleshooting

If channel choices are missing, select the acquisition root containing ScanInfo.xml rather than an individual image directory.

## Command reference

- **Plugins > Echo Analysis Pipeline**
