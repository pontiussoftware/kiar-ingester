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
import {combineLatest, first, map, Observable, shareReplay} from "rxjs";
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

  /** List of images that should be displayed. */
  public images: Array<string> = []

  /** Flag indicating that a re-ordering of images is being saved; disables dragging in the meantime. */
  public readonly reordering = signal(false)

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
      fileInput.addEventListener('change', async (event: Event) => {
        const target = event.target as HTMLInputElement;
        const file: File | null = target.files?.[0] || null;
        if (file) {
          this.collectionService.postCollectionImage(this.collectionId!!, file).subscribe({
            next: () => {
              this.snackBar.open(this.translate.instant('collection.dialog.messages.imageUploaded'), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
              this.reload(this.collectionId!!)
            },
            error: (err) => this.snackBar.open(this.translate.instant('collection.dialog.messages.imageUploadError', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
          });
        }
      });
      fileInput.click();
    }
  }

  /**
   * Moves an image to a new position after it has been dropped and persists the new order.
   * The new order is shown immediately and reverted if it cannot be saved.
   *
   * @param event The {@link CdkDragDrop} event.
   */
  public reorderImages(event: CdkDragDrop<string[]>) {
    if (this.collectionId == null || event.previousIndex === event.currentIndex) return
    const previous = this.images
    const reordered = [...previous]
    moveItemInArray(reordered, event.previousIndex, event.currentIndex)
    this.images = reordered
    this.reordering.set(true)
    this.collectionService.putCollectionImageOrder(this.collectionId, reordered).subscribe({
      next: () => this.reordering.set(false),
      error: (err) => {
        this.images = previous
        this.reordering.set(false)
        this.snackBar.open(this.translate.instant('collection.dialog.messages.imageReorderError', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
      }
    })
  }

  /**
   * Removes a deleted image from the list, so that subsequent re-orderings match the server state.
   *
   * @param name The name of the deleted image.
   */
  public onImageDeleted(name: string) {
    this.images = this.images.filter(i => i !== name)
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
        this.images = collection.images
      },
      error: (err) => this.snackBar.open(this.translate.instant('collection.dialog.messages.loadError', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), {duration: 2000} as MatSnackBarConfig)
    })
  }
}