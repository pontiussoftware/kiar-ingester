import {Component, inject, signal} from "@angular/core";
import {CdkDrag, CdkDragDrop, CdkDropList, moveItemInArray} from "@angular/cdk/drag-drop";
import {TranslatePipe, TranslateService} from "@ngx-translate/core";
import {toSignal} from "@angular/core/rxjs-interop";
import {FormArray, FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators} from "@angular/forms";
import {CollectionService, Institution, InstitutionService, ObjectCollection,} from "../../../../openapi";
import {
  MAT_DIALOG_DATA,
  MatDialogActions,
  MatDialogContent,
  MatDialogRef,
  MatDialogTitle
} from "@angular/material/dialog";
import {catchError, combineLatest, concatMap, first, from, map, Observable, of, shareReplay, toArray} from "rxjs";
import {MatSnackBar, MatSnackBarConfig} from "@angular/material/snack-bar";
import {MatError, MatFormField, MatInput, MatLabel} from "@angular/material/input";
import {MatOption, MatSelect} from "@angular/material/select";
import {MatCheckbox} from "@angular/material/checkbox";
import {MatButton, MatIconButton} from "@angular/material/button";
import {MatIcon} from "@angular/material/icon";
import {CollectionImageComponent} from "./collection-image.component";

@Component({
    selector: 'kiar-collection-dialog',
    templateUrl: './collection-dialog.component.html',
    styleUrls: ['./collection-dialog.component.scss'],
  imports: [MatDialogTitle, MatDialogContent, FormsModule, ReactiveFormsModule, MatFormField, MatLabel, MatInput, MatError, MatSelect, MatOption, MatCheckbox, MatIconButton, MatIcon, CollectionImageComponent, MatDialogActions, MatButton, TranslatePipe, CdkDropList, CdkDrag]
})
export class CollectionDialogComponent {
  /** The {@link InstitutionService} used to access institution data. */
  private institutionService = inject(InstitutionService);

  /** The {@link CollectionService} used to access collection data. */
  private collectionService = inject(CollectionService);

  /** The {@link MatDialogRef} used to interact with and close this dialog. */
  private dialogRef = inject<MatDialogRef<CollectionDialogComponent>>(MatDialogRef);

  /** The {@link MatSnackBar} used to display notifications. */
  private snackBar = inject(MatSnackBar);

  /** The {@link TranslateService} used to resolve user-facing messages. */
  private translate = inject(TranslateService);

  /** The ID of the {@link ObjectCollection} to edit, provided as dialog data (null when creating a new one). */
  protected collectionId = inject<number | null>(MAT_DIALOG_DATA);

  /** The {@link FormControl} that backs this {@link AddEntityMappingDialogComponent}. */
  public formControl: FormGroup

  /** {@link Observable} of the available {@link Institution}s; shared between {@link institutions} and {@link reload}. */
  private readonly institutions$ = this.institutionService.getInstitutions(0, 1000).pipe(
      first(),
      map(r => r.results),
      shareReplay(1)
  )

  /** A signal of the available {@link Institution}s. */
  public readonly institutions = toSignal(this.institutions$, {initialValue: [] as Array<Institution>})

  /** List of images that should be displayed (a signal, since the app uses zoneless change detection). */
  public readonly images = signal<Array<string>>([])

  /** Flag indicating that a re-ordering of images is being saved; disables dragging in the meantime. */
  public readonly reordering = signal(false)

  /** Flag indicating that images are being uploaded; disables uploading and re-ordering in the meantime. */
  public readonly uploading = signal(false)

  /** Flag indicating that files are currently being dragged over the dialog (used for highlighting the drop zone). */
  public readonly fileDragOver = signal(false)

  constructor() {
    /* Prepare empty form. */
    this.formControl = new FormGroup({
      name: new FormControl(null, [Validators.required, Validators.minLength(5)]),
      displayName: new FormControl(null, [Validators.required, Validators.minLength(5)]),
      description: new FormControl(null, [Validators.required]),
      institution: new FormControl<Institution | null>(null, [Validators.required]),
      publish: new FormControl(true, [Validators.required]),
      filters: new FormArray([
          new FormControl(null, [Validators.required]),
      ], [Validators.minLength(1)]),
    })

    /* Reload institution data. */
    if (this.collectionId) {
      this.reload(this.collectionId!!)
    }
  }

  /**
   * Lists filter criteria in this form.
   */
  get filters(): Array<FormControl> {
    return (this.formControl.get('filters') as FormArray<FormControl>).controls
  }

  /**
   * Adds a new filter criterion to the form.
   */
  public addFilter() {
    (this.formControl.get('filters') as FormArray<FormControl>).push(new FormControl(null, [Validators.required, Validators.minLength(5)]));
  }

  /**
   * Removes the filter criterion at the given index.
   *
   * @param index Of the criterion to remove.
   */
  public removeFilter(index: number) {
    (this.formControl.get('filters') as FormArray<FormControl>).removeAt(index);
  }

  /**
   * Saves the data in this {@link AddEntityMappingDialogComponent}.
   */
  public save() {
    if (this.formControl.valid) {
      /* Create institution. */
      let collection = {
        id: this.collectionId || undefined,
        name: this.formControl.get('name')?.value,
        displayName: this.formControl.get('displayName')?.value,
        description: this.formControl.get('description')?.value,
        institution: this.formControl.get('institution')?.value,
        publish: this.formControl.get('publish')?.value,
        filters: this.filters.map(f => f.value),
        images: [],
      } as ObjectCollection

      /* Save collection. */
      if (collection.id) {
        this.collectionService.putUpdateCollection(collection.id, collection).subscribe({
          next: (value) => {
            this.snackBar.open(value.description, this.translate.instant('common.action.dismiss'), { duration: 2000 } as MatSnackBarConfig);
            this.dialogRef.close(collection);
          },
          error: (err) => this.snackBar.open(this.translate.instant('collection.dialog.messages.updateError', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), { duration: 2000 } as MatSnackBarConfig),
        })
      } else {
        this.collectionService.postCreateCollection(collection).subscribe({
          next: (value) => {
            this.snackBar.open(value.description, this.translate.instant('common.action.dismiss'), { duration: 2000 } as MatSnackBarConfig);
            this.dialogRef.close(collection);
          },
          error: (err) => this.snackBar.open(this.translate.instant('collection.dialog.messages.createError', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), { duration: 2000 } as MatSnackBarConfig),
        })
      }
    }
  }

  /**
   * Opens the 'file open' dialog and starts image upload.
   */
  public uploadImage() {
    if (this.collectionId != null) {
      const fileInput: HTMLInputElement = document.createElement('input');
      fileInput.type = 'file';
      fileInput.accept = 'image/*';
      fileInput.multiple = true;
      fileInput.addEventListener('change', (event: Event) => {
        const target = event.target as HTMLInputElement;
        this.uploadFiles(Array.from(target.files ?? []));
      });
      fileInput.click();
    }
  }

  /**
   * Handles files being dragged over the dialog: allows dropping and highlights the drop zone.
   * Ignores drags that do not carry files (e.g. re-ordering of images).
   *
   * @param event The {@link DragEvent}.
   */
  public onFileDragOver(event: DragEvent) {
    if (this.collectionId == null || this.uploading() || !this.isFileDrag(event)) return
    event.preventDefault()
    if (event.dataTransfer) event.dataTransfer.dropEffect = 'copy'
    this.fileDragOver.set(true)
  }

  /**
   * Removes the drop zone highlight once files are dragged out of the dialog.
   *
   * @param event The {@link DragEvent}.
   */
  public onFileDragLeave(event: DragEvent) {
    const container = event.currentTarget as HTMLElement
    if (!container.contains(event.relatedTarget as Node | null)) {
      this.fileDragOver.set(false)
    }
  }

  /**
   * Handles files dropped onto the dialog and uploads the image files among them.
   *
   * @param event The {@link DragEvent}.
   */
  public onFileDrop(event: DragEvent) {
    if (this.collectionId == null || this.uploading() || !this.isFileDrag(event)) return
    event.preventDefault()
    this.fileDragOver.set(false)
    this.uploadFiles(Array.from(event.dataTransfer?.files ?? []))
  }

  /**
   * Checks whether a {@link DragEvent} carries files from outside the browser.
   *
   * @param event The {@link DragEvent} to check.
   */
  private isFileDrag(event: DragEvent): boolean {
    return event.dataTransfer?.types?.includes('Files') ?? false
  }

  /**
   * Uploads the provided files one after another (only image files are considered), then reloads the images
   * and reports the outcome.
   *
   * @param files The files to upload.
   */
  private uploadFiles(files: File[]) {
    const collectionId = this.collectionId
    const images = files.filter(f => f.type.startsWith('image/'))
    if (collectionId == null || images.length === 0) return
    this.uploading.set(true)
    from(images).pipe(
        concatMap(file => this.collectionService.postCollectionImage(collectionId, file).pipe(
            map(() => null),
            catchError(err => of((err?.error?.description ?? err?.message ?? '') as string))
        )),
        toArray()
    ).subscribe(results => {
      const errors = results.filter((r): r is string => r !== null)
      const uploaded = results.length - errors.length
      let message: string
      if (errors.length === 0) {
        message = uploaded === 1
            ? this.translate.instant('collection.dialog.messages.imageUploaded')
            : this.translate.instant('collection.dialog.messages.imagesUploaded', {count: uploaded})
      } else if (results.length === 1) {
        message = this.translate.instant('collection.dialog.messages.imageUploadError', {error: errors[0]})
      } else {
        message = this.translate.instant('collection.dialog.messages.imagesUploadPartial', {uploaded: uploaded, failed: errors.length, error: errors[0]})
      }
      this.snackBar.open(message, this.translate.instant('common.action.dismiss'), {duration: 4000} as MatSnackBarConfig)
      this.uploading.set(false)
      this.reloadImages(collectionId)
    })
  }

  /**
   * Moves an image to a new position after it has been dropped and persists the new order.
   * The new order is shown immediately; if it cannot be saved, the images are reloaded from the server,
   * since the local list may be out of date (e.g. after a change made elsewhere).
   *
   * @param event The {@link CdkDragDrop} event.
   */
  public reorderImages(event: CdkDragDrop<string[]>) {
    if (this.collectionId == null || event.previousIndex === event.currentIndex) return
    const collectionId = this.collectionId
    const reordered = [...this.images()]
    moveItemInArray(reordered, event.previousIndex, event.currentIndex)
    this.images.set(reordered)
    this.reordering.set(true)
    this.collectionService.putCollectionImageOrder(collectionId, reordered).subscribe({
      next: () => {
        this.reordering.set(false)
        this.snackBar.open(this.translate.instant('collection.dialog.messages.imageReordered'), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
      },
      error: (err) => {
        this.snackBar.open(this.translate.instant('collection.dialog.messages.imageReorderError', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
        this.reloadImages(collectionId)
      }
    })
  }

  /**
   * Reloads only the images of the collection from the server; leaves (possibly unsaved) form values untouched.
   * Re-enables re-ordering once done.
   *
   * @param id The ID of the collection to reload images for.
   */
  private reloadImages(id: number) {
    this.collectionService.getCollection(id).subscribe({
      next: (collection) => {
        this.images.set(collection.images ?? [])
        this.reordering.set(false)
      },
      error: (err) => {
        this.reordering.set(false)
        this.snackBar.open(this.translate.instant('collection.dialog.messages.loadError', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
      }
    })
  }

  /**
   * Deletes an image and, if successful, removes it from the list, so that subsequent re-orderings match the server state.
   *
   * @param name The name of the image to delete.
   */
  public deleteImage(name: string) {
    if (this.collectionId == null) return
    this.collectionService.deleteCollectionImage(this.collectionId, name).subscribe({
      next: () => {
        this.images.update(images => images.filter(i => i !== name))
        this.snackBar.open(this.translate.instant('collection.dialog.messages.imageDeleted'), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
      },
      error: (err) => this.snackBar.open(this.translate.instant('collection.dialog.messages.imageDeleteError', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
    })
  }

  /**
   * Reloads the current collection.
   *
   * @param id The ID of the collection to reload.
   */
  private reload(id: number) {
    combineLatest([this.collectionService.getCollection(id), this.institutions$]).subscribe({
      next: ([collection, institutions]) => {
        /* Update form control. */
        this.formControl.get('name')?.setValue(collection.name)
        this.formControl.get('displayName')?.setValue(collection.displayName)
        this.formControl.get('description')?.setValue(collection.description)
        this.formControl.get('institution')?.setValue(institutions.find(i => i.id === collection.institution?.id))
        this.formControl.get('publish')?.setValue(collection.publish)

        /* Update filters. */
        const filters = (this.formControl.get('filters') as FormArray<FormControl>)
        filters.clear()
        for (const filter of (collection.filters ?? [])) {
          filters.push(new FormControl(filter, [Validators.required, Validators.minLength(5)]));
        }
        if (filters.length == 0) {
          filters.push(new FormControl(null, [Validators.required, Validators.minLength(5)]));
        }

        /* Update images. */
        this.images.set(collection.images ?? [])
      },
      error: (err) => this.snackBar.open(this.translate.instant('collection.dialog.messages.loadError', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
    })
  }
}